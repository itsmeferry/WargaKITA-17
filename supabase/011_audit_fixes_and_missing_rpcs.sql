-- ============================================================================
-- WargaKITA RT 17 / RW 03 Kebonagung
-- Migration 011: Perbaikan Audit Menyeluruh, Skema Kolom/Tabel Terlewat,
--                RPC Missing (Password/Reset Bulanan/Batch Pembayaran), & RLS
-- Jalankan di Supabase SQL Editor (aman dijalankan berulang / idempotent)
-- ============================================================================
BEGIN;

CREATE EXTENSION IF NOT EXISTS pgcrypto;

-- 1. Pastikan tabel community_events tersedia dan RLS aktif
CREATE TABLE IF NOT EXISTS public.community_events (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  title TEXT NOT NULL,
  event_date DATE NOT NULL,
  event_time TEXT,
  location TEXT,
  description TEXT,
  created_by UUID REFERENCES public.profiles(id) ON DELETE SET NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

ALTER TABLE public.community_events
  ADD COLUMN IF NOT EXISTS event_time TEXT,
  ADD COLUMN IF NOT EXISTS location TEXT,
  ADD COLUMN IF NOT EXISTS description TEXT,
  ADD COLUMN IF NOT EXISTS created_by UUID REFERENCES public.profiles(id) ON DELETE SET NULL,
  ADD COLUMN IF NOT EXISTS created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW();

ALTER TABLE public.community_events ENABLE ROW LEVEL SECURITY;

CREATE INDEX IF NOT EXISTS idx_community_events_date
  ON public.community_events (event_date ASC);

-- 2. Tambahkan kolom yang dipakai aplikasi bila belum ada
ALTER TABLE public.residents
  ADD COLUMN IF NOT EXISTS notes TEXT;

ALTER TABLE public.cash_transactions
  ADD COLUMN IF NOT EXISTS payment_method TEXT,
  ADD COLUMN IF NOT EXISTS approval_status TEXT NOT NULL DEFAULT 'approved',
  ADD COLUMN IF NOT EXISTS approved_by UUID REFERENCES public.profiles(id) ON DELETE SET NULL,
  ADD COLUMN IF NOT EXISTS approved_at TIMESTAMPTZ,
  ADD COLUMN IF NOT EXISTS idempotency_key TEXT;

ALTER TABLE public.audit_logs
  ADD COLUMN IF NOT EXISTS "timestamp" TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  ADD COLUMN IF NOT EXISTS created_at TIMESTAMPTZ NOT NULL DEFAULT NOW();

UPDATE public.audit_logs
SET "timestamp" = COALESCE("timestamp", created_at, NOW()),
    created_at = COALESCE(created_at, "timestamp", NOW())
WHERE "timestamp" IS NULL OR created_at IS NULL;

CREATE OR REPLACE FUNCTION public.fn_sync_audit_logs_timestamp()
RETURNS TRIGGER
LANGUAGE plpgsql
SET search_path = public
AS $$
BEGIN
  NEW."timestamp" := COALESCE(NEW."timestamp", NEW.created_at, NOW());
  NEW.created_at := COALESCE(NEW.created_at, NEW."timestamp", NOW());
  RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_audit_logs_sync_ts ON public.audit_logs;
CREATE TRIGGER trg_audit_logs_sync_ts
  BEFORE INSERT ON public.audit_logs
  FOR EACH ROW
  EXECUTE FUNCTION public.fn_sync_audit_logs_timestamp();

CREATE INDEX IF NOT EXISTS idx_audit_logs_actor_ts
  ON public.audit_logs (actor_id, "timestamp" DESC);

-- 3. Izinkan household_number NULL bagi KK Kost / Tanpa No. KK dan tetap validasi 16 digit jika diisi
DO $$
DECLARE
  v_con TEXT;
BEGIN
  FOR v_con IN
    SELECT conname
    FROM pg_constraint
    WHERE conrelid = 'public.households'::regclass
      AND contype = 'c'
      AND pg_get_constraintdef(oid) ILIKE '%household_number%'
  LOOP
    EXECUTE format('ALTER TABLE public.households DROP CONSTRAINT IF EXISTS %I', v_con);
  END LOOP;
END $$;

ALTER TABLE public.households
  ALTER COLUMN household_number DROP NOT NULL;

UPDATE public.households
SET household_number = NULL
WHERE household_number IS NOT NULL AND TRIM(household_number) = '';

ALTER TABLE public.households
  ADD CONSTRAINT households_household_number_check
  CHECK (household_number IS NULL OR household_number ~ '^[0-9]{16}$');

-- Pastikan status approval & status transaksi tervalidasi aman
DO $$
DECLARE
  v_con TEXT;
BEGIN
  FOR v_con IN
    SELECT conname
    FROM pg_constraint
    WHERE conrelid = 'public.cash_transactions'::regclass
      AND contype = 'c'
      AND pg_get_constraintdef(oid) ILIKE '%approval_status%'
  LOOP
    EXECUTE format('ALTER TABLE public.cash_transactions DROP CONSTRAINT IF EXISTS %I', v_con);
  END LOOP;
END $$;

ALTER TABLE public.cash_transactions
  ADD CONSTRAINT cash_transactions_approval_status_check
  CHECK (approval_status IN ('pending', 'approved', 'rejected'));

CREATE UNIQUE INDEX IF NOT EXISTS idx_cash_tx_idempotency_key
  ON public.cash_transactions (idempotency_key)
  WHERE idempotency_key IS NOT NULL;

-- 4. RPC yang hilang di versi sebelumnya: ganti password awal, reset password user, reset data bulanan
CREATE OR REPLACE FUNCTION public.complete_first_password_change()
RETURNS VOID
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
BEGIN
  IF auth.uid() IS NULL THEN
    RAISE EXCEPTION 'Unauthorized';
  END IF;

  UPDATE public.profiles
  SET must_change_password = FALSE,
      updated_at = NOW()
  WHERE id = auth.uid() AND is_active = TRUE;

  INSERT INTO public.audit_logs(actor_id, action, entity_type, entity_id, reason)
  VALUES (auth.uid(), 'COMPLETE_FIRST_PASSWORD_CHANGE', 'profiles', auth.uid(), 'Aktivasi password baru selesai');
END;
$$;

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

  IF v_caller_role <> 'developer_admin' THEN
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

  IF v_caller_role <> 'developer_admin' THEN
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

-- 5. Perbarui record_payment_atomic & tambah record_payments_batch_atomic (1 kuitansi per transaksi batch)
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
  v_already_paid BIGINT;
  v_receipt TEXT;
  v_can_approve BOOLEAN;
  v_approval TEXT;
  v_method TEXT;
BEGIN
  IF NOT public.user_has_permission('canPay') THEN
    RAISE EXCEPTION 'Akses ditolak untuk peran ini';
  END IF;

  SELECT id INTO v_payment_id FROM public.payments WHERE idempotency_key = p_idempotency_key;
  IF v_payment_id IS NOT NULL THEN
    RETURN v_payment_id;
  END IF;

  SELECT amount_due INTO v_due_amount
  FROM public.household_dues
  WHERE id = p_due_id AND household_id = p_household_id;

  IF v_due_amount IS NULL THEN
    RAISE EXCEPTION 'Kewajiban tagihan tidak ditemukan';
  END IF;

  SELECT COALESCE(SUM(pa.amount_allocated), 0) INTO v_already_paid
  FROM public.payment_allocations pa
  JOIN public.payments p ON p.id = pa.payment_id
  WHERE pa.household_due_id = p_due_id AND p.status <> 'voided';

  IF p_amount <= 0 OR (v_already_paid + p_amount) > v_due_amount THEN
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

  INSERT INTO public.payments(household_id, amount_received, payment_method, receipt_number, idempotency_key, notes, created_by)
  VALUES (p_household_id, p_amount, v_method, v_receipt, p_idempotency_key, p_notes, auth.uid())
  RETURNING id INTO v_payment_id;

  INSERT INTO public.payment_allocations(payment_id, household_due_id, amount_allocated)
  VALUES (v_payment_id, p_due_id, p_amount);

  INSERT INTO public.cash_transactions(
    transaction_type, category, description, amount, payment_id, payment_method,
    reference_number, status, approval_status, approved_by, approved_at, created_by
  )
  VALUES (
    'income', 'Iuran Warga', 'Pembayaran iuran RT (' || v_receipt || ')',
    p_amount, v_payment_id, v_method, v_receipt, 'valid', v_approval,
    CASE WHEN v_can_approve THEN auth.uid() ELSE NULL END,
    CASE WHEN v_can_approve THEN NOW() ELSE NULL END,
    auth.uid()
  );

  INSERT INTO public.audit_logs(actor_id, action, entity_type, entity_id, reason)
  VALUES (auth.uid(), 'RECORD_PAYMENT', 'payments', v_payment_id, p_notes);

  RETURN v_payment_id;
END;
$$;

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
  v_due_id UUID;
  v_amt BIGINT;
  v_due_amount BIGINT;
  v_already_paid BIGINT;
  v_can_approve BOOLEAN;
  v_approval TEXT;
  v_method TEXT;
BEGIN
  IF NOT public.user_has_permission('canPay') THEN
    RAISE EXCEPTION 'Akses ditolak untuk peran ini';
  END IF;

  SELECT id, receipt_number, amount_received INTO v_payment_id, v_receipt, v_total_amount
  FROM public.payments
  WHERE idempotency_key = p_idempotency_key;

  IF v_payment_id IS NOT NULL THEN
    RETURN jsonb_build_object(
      'payment_id', v_payment_id,
      'receipt_number', v_receipt,
      'total_amount', v_total_amount,
      'idempotent', TRUE
    );
  END IF;

  IF p_items IS NULL OR jsonb_typeof(p_items) <> 'array' OR jsonb_array_length(p_items) = 0 THEN
    RAISE EXCEPTION 'Daftar item pembayaran tidak boleh kosong.';
  END IF;

  v_total_amount := 0;
  FOR v_item IN SELECT * FROM jsonb_array_elements(p_items)
  LOOP
    v_due_id := NULLIF(TRIM(v_item ->> 'due_id'), '')::UUID;
    v_amt := COALESCE((v_item ->> 'amount')::BIGINT, 0);

    SELECT amount_due INTO v_due_amount
    FROM public.household_dues
    WHERE id = v_due_id AND household_id = p_household_id
    FOR UPDATE;

    IF v_due_amount IS NULL THEN
      RAISE EXCEPTION 'Kewajiban tagihan % tidak ditemukan untuk KK ini.', v_due_id;
    END IF;

    SELECT COALESCE(SUM(pa.amount_allocated), 0) INTO v_already_paid
    FROM public.payment_allocations pa
    JOIN public.payments p ON p.id = pa.payment_id
    WHERE pa.household_due_id = v_due_id AND p.status <> 'voided';

    IF v_amt <= 0 OR (v_already_paid + v_amt) > v_due_amount THEN
      RAISE EXCEPTION 'Nominal pembayaran untuk tagihan % melebihi sisa tagihan.', v_due_id;
    END IF;

    v_total_amount := v_total_amount + v_amt;
  END LOOP;

  v_method := CASE
    WHEN p_method = 'QRIS' THEN 'QRIS'
    WHEN p_method = 'Transfer' THEN 'Transfer'
    ELSE 'Tunai'
  END;
  v_can_approve := public.user_has_permission('canApprove');
  v_approval := CASE WHEN v_can_approve THEN 'approved' ELSE 'pending' END;
  v_receipt := 'KWT-' || TO_CHAR(NOW() AT TIME ZONE 'Asia/Jakarta', 'YYYYMMDD-HH24MISS') || '-' || UPPER(SUBSTRING(REPLACE(gen_random_uuid()::TEXT, '-', '') FROM 1 FOR 4));

  INSERT INTO public.payments(household_id, amount_received, payment_method, receipt_number, idempotency_key, notes, created_by)
  VALUES (p_household_id, v_total_amount, v_method, v_receipt, p_idempotency_key, p_notes, auth.uid())
  RETURNING id INTO v_payment_id;

  FOR v_item IN SELECT * FROM jsonb_array_elements(p_items)
  LOOP
    INSERT INTO public.payment_allocations(payment_id, household_due_id, amount_allocated)
    VALUES (
      v_payment_id,
      NULLIF(TRIM(v_item ->> 'due_id'), '')::UUID,
      (v_item ->> 'amount')::BIGINT
    );
  END LOOP;

  INSERT INTO public.cash_transactions(
    transaction_type, category, description, amount, payment_id, payment_method,
    reference_number, status, approval_status, approved_by, approved_at, created_by
  )
  VALUES (
    'income', 'Iuran Warga', 'Pembayaran iuran RT (' || v_receipt || ')',
    v_total_amount, v_payment_id, v_method, v_receipt, 'valid', v_approval,
    CASE WHEN v_can_approve THEN auth.uid() ELSE NULL END,
    CASE WHEN v_can_approve THEN NOW() ELSE NULL END,
    auth.uid()
  );

  INSERT INTO public.audit_logs(actor_id, action, entity_type, entity_id, reason)
  VALUES (auth.uid(), 'RECORD_PAYMENT_BATCH', 'payments', v_payment_id, p_notes);

  RETURN jsonb_build_object(
    'payment_id', v_payment_id,
    'receipt_number', v_receipt,
    'total_amount', v_total_amount,
    'approval_status', v_approval,
    'idempotent', FALSE
  );
END;
$$;

GRANT EXECUTE ON FUNCTION public.complete_first_password_change() TO authenticated;
GRANT EXECUTE ON FUNCTION public.developer_reset_user_password(TEXT, TEXT) TO authenticated;
GRANT EXECUTE ON FUNCTION public.developer_reset_monthly_data(INT, INT) TO authenticated;
GRANT EXECUTE ON FUNCTION public.record_payment_atomic(UUID, UUID, BIGINT, TEXT, TEXT, TEXT) TO authenticated;
GRANT EXECUTE ON FUNCTION public.record_payments_batch_atomic(UUID, JSONB, TEXT, TEXT, TEXT) TO authenticated;

-- 6. Lengkapi & perketat seluruh kebijakan RLS yang sebelumnya hilang atau terlalu sempit
-- profiles
DROP POLICY IF EXISTS "read_own_or_dev_profiles" ON public.profiles;
CREATE POLICY "read_own_or_dev_profiles" ON public.profiles FOR SELECT
  USING (id = auth.uid() OR public.current_user_role() = 'developer_admin');

DROP POLICY IF EXISTS "update_own_profile_display" ON public.profiles;
CREATE POLICY "update_own_profile_display" ON public.profiles FOR UPDATE
  USING (id = auth.uid() AND is_active = TRUE)
  WITH CHECK (
    id = auth.uid()
    AND is_active = TRUE
    AND role = (SELECT p.role FROM public.profiles p WHERE p.id = auth.uid())
    AND custom_permissions IS NOT DISTINCT FROM (SELECT p.custom_permissions FROM public.profiles p WHERE p.id = auth.uid())
  );

-- households (izinkan edit oleh canEditWarga/canDeleteWarga, hapus oleh canDeleteWarga)
DROP POLICY IF EXISTS "update_households_pakrt" ON public.households;
CREATE POLICY "update_households_pakrt" ON public.households FOR UPDATE
  USING (public.user_has_permission('canEditWarga') OR public.user_has_permission('canDeleteWarga'))
  WITH CHECK (public.user_has_permission('canEditWarga') OR public.user_has_permission('canDeleteWarga'));

DROP POLICY IF EXISTS "delete_households_authorized" ON public.households;
CREATE POLICY "delete_households_authorized" ON public.households FOR DELETE
  USING (public.user_has_permission('canDeleteWarga'));

-- residents (izinkan update oleh canEditWarga/canDeleteWarga, delete oleh canDeleteWarga)
DROP POLICY IF EXISTS "update_residents_pakrt" ON public.residents;
CREATE POLICY "update_residents_pakrt" ON public.residents FOR UPDATE
  USING (public.user_has_permission('canEditWarga') OR public.user_has_permission('canDeleteWarga'))
  WITH CHECK (public.user_has_permission('canEditWarga') OR public.user_has_permission('canDeleteWarga'));

DROP POLICY IF EXISTS "delete_residents_authorized" ON public.residents;
CREATE POLICY "delete_residents_authorized" ON public.residents FOR DELETE
  USING (public.user_has_permission('canDeleteWarga'));

-- household_dues (izinkan delete saat penyesuaian Janda/Kost/Tunggakan Manual oleh role berwenang)
DROP POLICY IF EXISTS "delete_dues_authorized" ON public.household_dues;
CREATE POLICY "delete_dues_authorized" ON public.household_dues FOR DELETE
  USING (
    public.user_has_permission('canEditWarga')
    OR public.user_has_permission('canDeleteWarga')
    OR public.user_has_permission('canManageManualArrears')
  );

-- payment_allocations (sebelumnya RLS aktif tanpa policy SELECT!)
DROP POLICY IF EXISTS "active_staff_read_payment_allocations" ON public.payment_allocations;
CREATE POLICY "active_staff_read_payment_allocations" ON public.payment_allocations FOR SELECT
  USING (public.current_user_role() IS NOT NULL);

-- cash_transactions (izinkan insert kas bagi pemilik izin canCash dengan validasi approval)
DROP POLICY IF EXISTS "insert_cash_authorized" ON public.cash_transactions;
CREATE POLICY "insert_cash_authorized" ON public.cash_transactions FOR INSERT
  WITH CHECK (
    public.user_has_permission('canCash')
    AND created_by = auth.uid()
    AND status IN ('valid', 'voided')
    AND (
      approval_status = 'pending'
      OR (approval_status = 'approved' AND public.user_has_permission('canApprove'))
    )
  );

-- cash_opening_balances (sebelumnya RLS aktif tanpa policy!)
DROP POLICY IF EXISTS "active_staff_read_opening_balances" ON public.cash_opening_balances;
CREATE POLICY "active_staff_read_opening_balances" ON public.cash_opening_balances FOR SELECT
  USING (public.current_user_role() IS NOT NULL);

DROP POLICY IF EXISTS "insert_opening_balances_authorized" ON public.cash_opening_balances;
CREATE POLICY "insert_opening_balances_authorized" ON public.cash_opening_balances FOR INSERT
  WITH CHECK (public.user_has_permission('canEditOpening') AND approved_by = auth.uid());

DROP POLICY IF EXISTS "update_opening_balances_authorized" ON public.cash_opening_balances;
CREATE POLICY "update_opening_balances_authorized" ON public.cash_opening_balances FOR UPDATE
  USING (public.user_has_permission('canEditOpening'))
  WITH CHECK (public.user_has_permission('canEditOpening') AND approved_by = auth.uid());

-- audit_logs (izinkan insert log milik sendiri bagi seluruh pengurus aktif & select log sendiri atau pimpinan)
DROP POLICY IF EXISTS "read_audit_logs" ON public.audit_logs;
CREATE POLICY "read_audit_logs" ON public.audit_logs FOR SELECT
  USING (
    actor_id = auth.uid()
    OR public.current_user_role() IN ('pak_rt', 'wakil_rt', 'developer_admin')
  );

DROP POLICY IF EXISTS "insert_own_audit_logs" ON public.audit_logs;
CREATE POLICY "insert_own_audit_logs" ON public.audit_logs FOR INSERT
  WITH CHECK (public.current_user_role() IS NOT NULL AND actor_id = auth.uid());

-- community_events
DROP POLICY IF EXISTS "active_staff_read_events" ON public.community_events;
CREATE POLICY "active_staff_read_events" ON public.community_events FOR SELECT
  USING (public.current_user_role() IS NOT NULL);

DROP POLICY IF EXISTS "insert_events_authorized" ON public.community_events;
CREATE POLICY "insert_events_authorized" ON public.community_events FOR INSERT
  WITH CHECK (public.user_has_permission('canEditCalendar'));

DROP POLICY IF EXISTS "update_events_authorized" ON public.community_events;
CREATE POLICY "update_events_authorized" ON public.community_events FOR UPDATE
  USING (public.user_has_permission('canEditCalendar'))
  WITH CHECK (public.user_has_permission('canEditCalendar'));

DROP POLICY IF EXISTS "delete_events_authorized" ON public.community_events;
CREATE POLICY "delete_events_authorized" ON public.community_events FOR DELETE
  USING (public.user_has_permission('canEditCalendar'));

COMMIT;
