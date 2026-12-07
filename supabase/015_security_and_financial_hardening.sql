-- WargaKITA 17 — Migration 015
-- Security & Financial Integrity Hardening (Repository Ready — Requires Owner Review Before Live Apply)
-- Note: Migration 014 is tracked on side branch fix/security-rpc-privileges-001 (PR #1).
-- This migration uses 015 to avoid filename conflicts while hardening search_path,
-- duplicate due_id batch payment validation, FOR UPDATE locking, NULL-safe developer checks,
-- and EXECUTE privileges on operational and developer RPCs.

BEGIN;

-- 1. Harden current_user_role() with explicit search_path
CREATE OR REPLACE FUNCTION public.current_user_role()
RETURNS TEXT
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
  SELECT role FROM public.profiles WHERE id = auth.uid() AND is_active = TRUE;
$$;

-- 2. Harden developer_reset_user_password with NULL-safe role check
DROP FUNCTION IF EXISTS public.developer_reset_user_password(TEXT, TEXT);
CREATE OR REPLACE FUNCTION public.developer_reset_user_password(
  p_target_email TEXT,
  p_new_password TEXT
) RETURNS VOID
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, auth, extensions
AS $$
DECLARE
  v_caller_role TEXT;
  v_target_id UUID;
  v_clean_email TEXT := LOWER(TRIM(COALESCE(p_target_email, '')));
  v_clean_pass TEXT := TRIM(COALESCE(p_new_password, ''));
BEGIN
  SELECT role INTO v_caller_role
  FROM public.profiles
  WHERE id = auth.uid() AND is_active = TRUE;

  IF v_caller_role IS DISTINCT FROM 'developer_admin' THEN
    RAISE EXCEPTION 'Hanya developer_admin yang diizinkan mereset password user.';
  END IF;
  IF v_clean_email = '' THEN
    RAISE EXCEPTION 'Email target wajib diisi.';
  END IF;
  IF LENGTH(v_clean_pass) < 8 THEN
    RAISE EXCEPTION 'Password baru minimal 8 karakter.';
  END IF;

  SELECT id INTO v_target_id
  FROM auth.users
  WHERE LOWER(email) = v_clean_email
  LIMIT 1;

  IF v_target_id IS NULL THEN
    RAISE EXCEPTION 'Akun dengan email % tidak ditemukan.', p_target_email;
  END IF;

  UPDATE auth.users
  SET encrypted_password = crypt(v_clean_pass, gen_salt('bf')),
      updated_at = NOW()
  WHERE id = v_target_id;

  UPDATE public.profiles
  SET must_change_password = FALSE,
      updated_at = NOW()
  WHERE id = v_target_id;

  INSERT INTO public.audit_logs(actor_id, action, entity_type, entity_id, reason)
  VALUES (auth.uid(), 'DEVELOPER_RESET_PASSWORD', 'profiles', v_target_id, 'Reset password untuk ' || v_clean_email);
END;
$$;

-- 3. Harden developer_reset_monthly_data with NULL-safe role check
DROP FUNCTION IF EXISTS public.developer_reset_monthly_data(INT, INT);
CREATE OR REPLACE FUNCTION public.developer_reset_monthly_data(
  p_month INT,
  p_year INT
) RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
  v_caller_role TEXT;
  v_start TIMESTAMPTZ;
  v_end TIMESTAMPTZ;
  v_del_alloc INT := 0;
  v_del_tx INT := 0;
  v_del_pay INT := 0;
  v_del_open INT := 0;
BEGIN
  SELECT role INTO v_caller_role
  FROM public.profiles
  WHERE id = auth.uid() AND is_active = TRUE;

  IF v_caller_role IS DISTINCT FROM 'developer_admin' THEN
    RAISE EXCEPTION 'Hanya developer_admin yang diizinkan mereset data bulanan.';
  END IF;
  IF p_month < 1 OR p_month > 12 OR p_year < 2020 OR p_year > 2099 THEN
    RAISE EXCEPTION 'Periode bulan/tahun tidak valid.';
  END IF;

  v_start := make_timestamptz(p_year, p_month, 1, 0, 0, 0, 'Asia/Jakarta');
  v_end := v_start + INTERVAL '1 month';

  DELETE FROM public.payment_allocations pa
  USING public.payments p
  WHERE pa.payment_id = p.id
    AND p.payment_date >= v_start
    AND p.payment_date < v_end;
  GET DIAGNOSTICS v_del_alloc = ROW_COUNT;

  DELETE FROM public.cash_transactions
  WHERE (transaction_date >= v_start AND transaction_date < v_end)
     OR payment_id IN (
       SELECT id FROM public.payments
       WHERE payment_date >= v_start AND payment_date < v_end
     );
  GET DIAGNOSTICS v_del_tx = ROW_COUNT;

  DELETE FROM public.payments
  WHERE payment_date >= v_start
    AND payment_date < v_end;
  GET DIAGNOSTICS v_del_pay = ROW_COUNT;

  DELETE FROM public.cash_opening_balances
  WHERE period_month = p_month
    AND period_year = p_year;
  GET DIAGNOSTICS v_del_open = ROW_COUNT;

  INSERT INTO public.audit_logs(actor_id, action, entity_type, entity_id, reason)
  VALUES (
    auth.uid(),
    'DEVELOPER_RESET_MONTHLY_DATA',
    'cash_transactions',
    NULL,
    'Reset periode ' || LPAD(p_month::TEXT, 2, '0') || '/' || p_year::TEXT ||
    ' (tx=' || v_del_tx::TEXT || ', pay=' || v_del_pay::TEXT || ', alloc=' || v_del_alloc::TEXT || ')'
  );

  RETURN jsonb_build_object(
    'deleted_allocations', v_del_alloc,
    'deleted_cash_transactions', v_del_tx,
    'deleted_payments', v_del_pay,
    'deleted_opening_balances', v_del_open
  );
END;
$$;

-- 4. Harden record_payment_atomic with FOR UPDATE lock on household_dues
DROP FUNCTION IF EXISTS public.record_payment_atomic(UUID, UUID, BIGINT, TEXT, TEXT, TEXT);
CREATE OR REPLACE FUNCTION public.record_payment_atomic(
  p_household_id UUID,
  p_due_id UUID,
  p_amount BIGINT,
  p_method TEXT,
  p_idempotency_key TEXT,
  p_notes TEXT DEFAULT NULL
) RETURNS UUID
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
  v_payment_id UUID;
  v_due_amount BIGINT;
  v_already_paid BIGINT := 0;
  v_receipt TEXT;
  v_can_approve BOOLEAN;
  v_approval TEXT;
  v_method TEXT;
  v_idemp TEXT := NULLIF(TRIM(COALESCE(p_idempotency_key, '')), '');
BEGIN
  IF NOT public.user_has_permission('canPay') THEN
    RAISE EXCEPTION 'Akses ditolak untuk peran ini';
  END IF;

  IF p_amount IS NULL OR p_amount <= 0 THEN
    RAISE EXCEPTION 'Nominal pembayaran harus lebih dari nol';
  END IF;

  IF v_idemp IS NOT NULL THEN
    SELECT id INTO v_payment_id
    FROM public.payments
    WHERE idempotency_key::TEXT = v_idemp
    LIMIT 1;

    IF v_payment_id IS NOT NULL THEN
      RETURN v_payment_id;
    END IF;
  END IF;

  SELECT amount_due INTO v_due_amount
  FROM public.household_dues
  WHERE id = p_due_id AND household_id = p_household_id
  FOR UPDATE;

  IF v_due_amount IS NULL THEN
    RAISE EXCEPTION 'Kewajiban tagihan tidak ditemukan';
  END IF;

  SELECT COALESCE(SUM(pa.amount_allocated), 0) INTO v_already_paid
  FROM public.payment_allocations pa
  JOIN public.payments p ON p.id = pa.payment_id
  WHERE pa.household_due_id = p_due_id AND p.status <> 'voided';

  IF (v_already_paid + p_amount) > v_due_amount THEN
    RAISE EXCEPTION 'Nominal pembayaran melebihi sisa tagihan';
  END IF;

  v_method := CASE
    WHEN p_method = 'QRIS' THEN 'QRIS'
    WHEN p_method = 'Transfer' THEN 'Transfer'
    ELSE 'Tunai'
  END;
  v_can_approve := public.user_has_permission('canApprove');
  v_approval := CASE WHEN v_can_approve THEN 'approved' ELSE 'pending' END;
  v_receipt := 'KWT-' || TO_CHAR(NOW() AT TIME ZONE 'Asia/Jakarta', 'YYYYMMDD-HH24MISS') || '-' || UPPER(SUBSTRING(REPLACE(gen_random_uuid()::TEXT, '-', '') FROM 1 FOR 4));

  INSERT INTO public.payments(household_id, amount_received, payment_method, receipt_number, idempotency_key, status, notes, created_by)
  VALUES (p_household_id, p_amount, v_method, v_receipt, COALESCE(v_idemp, gen_random_uuid()::TEXT), 'posted', p_notes, auth.uid())
  RETURNING id INTO v_payment_id;

  INSERT INTO public.payment_allocations(payment_id, household_due_id, amount_allocated)
  VALUES (v_payment_id, p_due_id, p_amount);

  INSERT INTO public.cash_transactions(
    transaction_type, category, description, amount, payment_id, payment_method,
    reference_number, status, approval_status, approved_by, approved_at, created_by
  )
  VALUES (
    'income', 'Iuran Warga', 'Pembayaran iuran RT (' || v_receipt || ')',
    p_amount, v_payment_id, v_method, v_receipt, 'posted', v_approval,
    CASE WHEN v_can_approve THEN auth.uid() ELSE NULL END,
    CASE WHEN v_can_approve THEN NOW() ELSE NULL END,
    auth.uid()
  );

  BEGIN
    INSERT INTO public.audit_logs(actor_id, action, entity_type, entity_id, reason)
    VALUES (auth.uid(), 'RECORD_PAYMENT', 'payments', v_payment_id, p_notes);
  EXCEPTION WHEN OTHERS THEN
    NULL;
  END;

  RETURN v_payment_id;
END;
$$;

-- 5. Harden record_payments_batch_atomic:
--    Validate each item amount > 0, reject/aggregate duplicate due_id totals cumulatively,
--    and lock household_dues rows in deterministic UUID order to prevent concurrent overpayment.
DROP FUNCTION IF EXISTS public.record_payments_batch_atomic(UUID, JSONB, TEXT, TEXT, TEXT);
CREATE OR REPLACE FUNCTION public.record_payments_batch_atomic(
  p_household_id UUID,
  p_items JSONB,
  p_method TEXT,
  p_idempotency_key TEXT,
  p_notes TEXT DEFAULT NULL
) RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
  v_payment_id UUID;
  v_receipt TEXT;
  v_total_amount BIGINT := 0;
  v_item JSONB;
  v_agg RECORD;
  v_due_amount BIGINT;
  v_already_paid BIGINT;
  v_can_approve BOOLEAN;
  v_approval TEXT;
  v_method TEXT;
  v_idemp TEXT := NULLIF(TRIM(COALESCE(p_idempotency_key, '')), '');
BEGIN
  IF NOT public.user_has_permission('canPay') THEN
    RAISE EXCEPTION 'Akses ditolak untuk peran ini';
  END IF;

  IF v_idemp IS NOT NULL THEN
    SELECT id, receipt_number, amount_received INTO v_payment_id, v_receipt, v_total_amount
    FROM public.payments
    WHERE idempotency_key::TEXT = v_idemp
    LIMIT 1;

    IF v_payment_id IS NOT NULL THEN
      RETURN jsonb_build_object(
        'payment_id', v_payment_id,
        'receipt_number', v_receipt,
        'total_amount', v_total_amount,
        'idempotent', TRUE
      );
    END IF;
  END IF;

  IF p_items IS NULL OR jsonb_typeof(p_items) <> 'array' OR jsonb_array_length(p_items) = 0 THEN
    RAISE EXCEPTION 'Daftar item pembayaran tidak boleh kosong.';
  END IF;

  -- Reject any single item with null due_id or non-positive amount before aggregation
  FOR v_item IN SELECT * FROM jsonb_array_elements(p_items)
  LOOP
    IF NULLIF(TRIM(v_item ->> 'due_id'), '') IS NULL THEN
      RAISE EXCEPTION 'Item pembayaran harus menyertakan due_id yang valid.';
    END IF;
    IF COALESCE((v_item ->> 'amount')::BIGINT, 0) <= 0 THEN
      RAISE EXCEPTION 'Nominal setiap item pembayaran harus lebih dari nol.';
    END IF;
  END LOOP;

  -- Aggregate requested amount per due_id in deterministic UUID order and lock rows FOR UPDATE
  v_total_amount := 0;
  FOR v_agg IN
    SELECT
      NULLIF(TRIM(elem ->> 'due_id'), '')::UUID AS due_id,
      SUM((elem ->> 'amount')::BIGINT) AS requested_amount
    FROM jsonb_array_elements(p_items) AS elem
    GROUP BY 1
    ORDER BY 1
  LOOP
    SELECT amount_due INTO v_due_amount
    FROM public.household_dues
    WHERE id = v_agg.due_id AND household_id = p_household_id
    FOR UPDATE;

    IF v_due_amount IS NULL THEN
      RAISE EXCEPTION 'Kewajiban tagihan % tidak ditemukan untuk KK ini.', v_agg.due_id;
    END IF;

    SELECT COALESCE(SUM(pa.amount_allocated), 0) INTO v_already_paid
    FROM public.payment_allocations pa
    JOIN public.payments p ON p.id = pa.payment_id
    WHERE pa.household_due_id = v_agg.due_id AND p.status <> 'voided';

    IF v_agg.requested_amount <= 0 OR (v_already_paid + v_agg.requested_amount) > v_due_amount THEN
      RAISE EXCEPTION 'Nominal kumulatif pembayaran untuk tagihan % melebihi sisa tagihan.', v_agg.due_id;
    END IF;

    v_total_amount := v_total_amount + v_agg.requested_amount;
  END LOOP;

  v_method := CASE
    WHEN p_method = 'QRIS' THEN 'QRIS'
    WHEN p_method = 'Transfer' THEN 'Transfer'
    ELSE 'Tunai'
  END;
  v_can_approve := public.user_has_permission('canApprove');
  v_approval := CASE WHEN v_can_approve THEN 'approved' ELSE 'pending' END;
  v_receipt := 'KWT-' || TO_CHAR(NOW() AT TIME ZONE 'Asia/Jakarta', 'YYYYMMDD-HH24MISS') || '-' || UPPER(SUBSTRING(REPLACE(gen_random_uuid()::TEXT, '-', '') FROM 1 FOR 4));

  INSERT INTO public.payments(household_id, amount_received, payment_method, receipt_number, idempotency_key, status, notes, created_by)
  VALUES (p_household_id, v_total_amount, v_method, v_receipt, COALESCE(v_idemp, gen_random_uuid()::TEXT), 'posted', p_notes, auth.uid())
  RETURNING id INTO v_payment_id;

  FOR v_agg IN
    SELECT
      NULLIF(TRIM(elem ->> 'due_id'), '')::UUID AS due_id,
      SUM((elem ->> 'amount')::BIGINT) AS requested_amount
    FROM jsonb_array_elements(p_items) AS elem
    GROUP BY 1
    ORDER BY 1
  LOOP
    INSERT INTO public.payment_allocations(payment_id, household_due_id, amount_allocated)
    VALUES (v_payment_id, v_agg.due_id, v_agg.requested_amount);
  END LOOP;

  INSERT INTO public.cash_transactions(
    transaction_type, category, description, amount, payment_id, payment_method,
    reference_number, status, approval_status, approved_by, approved_at, created_by
  )
  VALUES (
    'income', 'Iuran Warga', 'Pembayaran iuran RT (' || v_receipt || ')',
    v_total_amount, v_payment_id, v_method, v_receipt, 'posted', v_approval,
    CASE WHEN v_can_approve THEN auth.uid() ELSE NULL END,
    CASE WHEN v_can_approve THEN NOW() ELSE NULL END,
    auth.uid()
  );

  BEGIN
    INSERT INTO public.audit_logs(actor_id, action, entity_type, entity_id, reason)
    VALUES (auth.uid(), 'RECORD_PAYMENT_BATCH', 'payments', v_payment_id, p_notes);
  EXCEPTION WHEN OTHERS THEN
    NULL;
  END;

  RETURN jsonb_build_object(
    'payment_id', v_payment_id,
    'receipt_number', v_receipt,
    'total_amount', v_total_amount,
    'idempotent', FALSE
  );
END;
$$;

-- 6. Revoke default PUBLIC / anon EXECUTE privileges on SECURITY DEFINER operational & developer RPCs
REVOKE ALL ON FUNCTION public.current_user_role() FROM PUBLIC, anon;
REVOKE ALL ON FUNCTION public.record_payment_atomic(UUID, UUID, BIGINT, TEXT, TEXT, TEXT) FROM PUBLIC, anon;
REVOKE ALL ON FUNCTION public.record_payments_batch_atomic(UUID, JSONB, TEXT, TEXT, TEXT) FROM PUBLIC, anon;
REVOKE ALL ON FUNCTION public.developer_reset_user_password(TEXT, TEXT) FROM PUBLIC, anon;
REVOKE ALL ON FUNCTION public.developer_reset_monthly_data(INT, INT) FROM PUBLIC, anon;

GRANT EXECUTE ON FUNCTION public.current_user_role() TO authenticated;
GRANT EXECUTE ON FUNCTION public.record_payment_atomic(UUID, UUID, BIGINT, TEXT, TEXT, TEXT) TO authenticated;
GRANT EXECUTE ON FUNCTION public.record_payments_batch_atomic(UUID, JSONB, TEXT, TEXT, TEXT) TO authenticated;
GRANT EXECUTE ON FUNCTION public.developer_reset_user_password(TEXT, TEXT) TO authenticated;
GRANT EXECUTE ON FUNCTION public.developer_reset_monthly_data(INT, INT) TO authenticated;

DO $$
DECLARE
  v_sig TEXT;
BEGIN
  FOREACH v_sig IN ARRAY ARRAY[
    'public.user_has_permission(text)',
    'public.ensure_period_dues(integer, integer)',
    'public.upsert_manual_household_due(uuid, uuid, integer, bigint, text)',
    'public.complete_first_password_change()'
  ] LOOP
    IF to_regprocedure(v_sig) IS NOT NULL THEN
      EXECUTE format('REVOKE ALL ON FUNCTION %s FROM PUBLIC, anon', v_sig);
      EXECUTE format('GRANT EXECUTE ON FUNCTION %s TO authenticated', v_sig);
    END IF;
  END LOOP;

  -- Trigger functions should not be invocable as standalone RPCs
  FOREACH v_sig IN ARRAY ARRAY[
    'public.fn_auto_create_dues_for_new_household()',
    'public.fn_sync_audit_logs_timestamp()'
  ] LOOP
    IF to_regprocedure(v_sig) IS NOT NULL THEN
      EXECUTE format('REVOKE ALL ON FUNCTION %s FROM PUBLIC, anon, authenticated', v_sig);
    END IF;
  END LOOP;
END;
$$;

COMMIT;
