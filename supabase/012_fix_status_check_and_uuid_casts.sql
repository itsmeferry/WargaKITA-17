-- ============================================================================
-- WargaKITA RT 17 / RW 03 Kebonagung
-- Migration 012: Perbaikan Check Constraint Status Kas/Pembayaran ('posted'/'valid')
--                & Normalisasi Tipe Kolom idempotency_key / audit_logs (Fix uuid = text)
-- Jalankan di Supabase SQL Editor (aman dijalankan berulang / idempotent)
-- ============================================================================
BEGIN;

-- 1. Pastikan kolom idempotency_key di payments & cash_transactions bertipe TEXT
--    (Jika DB lama memakai UUID, ubah aman ke TEXT agar key string & UUID keduanya valid)
DO $$
DECLARE
  v_type TEXT;
  v_idx TEXT;
  v_con TEXT;
BEGIN
  -- A. public.payments.idempotency_key
  SELECT data_type INTO v_type
  FROM information_schema.columns
  WHERE table_schema = 'public' AND table_name = 'payments' AND column_name = 'idempotency_key';

  IF v_type IS NULL THEN
    ALTER TABLE public.payments ADD COLUMN idempotency_key TEXT;
  ELSIF v_type = 'uuid' THEN
    FOR v_con IN
      SELECT c.conname
      FROM pg_constraint c
      JOIN pg_attribute a ON a.attrelid = c.conrelid AND a.attnum = ANY(c.conkey)
      WHERE c.conrelid = 'public.payments'::regclass
        AND a.attname = 'idempotency_key'
    LOOP
      EXECUTE format('ALTER TABLE public.payments DROP CONSTRAINT IF EXISTS %I', v_con);
    END LOOP;

    FOR v_idx IN
      SELECT indexname
      FROM pg_indexes
      WHERE schemaname = 'public'
        AND tablename = 'payments'
        AND indexdef ILIKE '%idempotency_key%'
    LOOP
      EXECUTE format('DROP INDEX IF EXISTS public.%I', v_idx);
    END LOOP;

    ALTER TABLE public.payments
      ALTER COLUMN idempotency_key TYPE TEXT USING idempotency_key::TEXT;
  END IF;

  IF NOT EXISTS (
    SELECT 1 FROM pg_indexes
    WHERE schemaname = 'public' AND tablename = 'payments' AND indexdef ILIKE '%(idempotency_key)%'
  ) THEN
    CREATE UNIQUE INDEX idx_payments_idempotency_key_unique
      ON public.payments (idempotency_key)
      WHERE idempotency_key IS NOT NULL;
  END IF;

  -- B. public.cash_transactions.idempotency_key
  SELECT data_type INTO v_type
  FROM information_schema.columns
  WHERE table_schema = 'public' AND table_name = 'cash_transactions' AND column_name = 'idempotency_key';

  IF v_type IS NULL THEN
    ALTER TABLE public.cash_transactions ADD COLUMN idempotency_key TEXT;
  ELSIF v_type = 'uuid' THEN
    FOR v_con IN
      SELECT c.conname
      FROM pg_constraint c
      JOIN pg_attribute a ON a.attrelid = c.conrelid AND a.attnum = ANY(c.conkey)
      WHERE c.conrelid = 'public.cash_transactions'::regclass
        AND a.attname = 'idempotency_key'
    LOOP
      EXECUTE format('ALTER TABLE public.cash_transactions DROP CONSTRAINT IF EXISTS %I', v_con);
    END LOOP;

    FOR v_idx IN
      SELECT indexname
      FROM pg_indexes
      WHERE schemaname = 'public'
        AND tablename = 'cash_transactions'
        AND indexdef ILIKE '%idempotency_key%'
    LOOP
      EXECUTE format('DROP INDEX IF EXISTS public.%I', v_idx);
    END LOOP;

    ALTER TABLE public.cash_transactions
      ALTER COLUMN idempotency_key TYPE TEXT USING idempotency_key::TEXT;
  END IF;

  IF NOT EXISTS (
    SELECT 1 FROM pg_indexes
    WHERE schemaname = 'public' AND tablename = 'cash_transactions' AND indexdef ILIKE '%(idempotency_key)%'
  ) THEN
    CREATE UNIQUE INDEX idx_cash_tx_idempotency_key
      ON public.cash_transactions (idempotency_key)
      WHERE idempotency_key IS NOT NULL;
  END IF;
END $$;

-- 2. Selaraskan CHECK constraint status & payment_method pada cash_transactions dan payments
DO $$
DECLARE
  v_con TEXT;
BEGIN
  -- Drop constraint status lama pada cash_transactions (selain approval_status)
  FOR v_con IN
    SELECT conname
    FROM pg_constraint
    WHERE conrelid = 'public.cash_transactions'::regclass
      AND contype = 'c'
      AND pg_get_constraintdef(oid) ~* '\mstatus\M'
      AND pg_get_constraintdef(oid) !~* 'approval_status'
  LOOP
    EXECUTE format('ALTER TABLE public.cash_transactions DROP CONSTRAINT IF EXISTS %I', v_con);
  END LOOP;

  -- Drop constraint status lama pada payments
  FOR v_con IN
    SELECT conname
    FROM pg_constraint
    WHERE conrelid = 'public.payments'::regclass
      AND contype = 'c'
      AND pg_get_constraintdef(oid) ~* '\mstatus\M'
  LOOP
    EXECUTE format('ALTER TABLE public.payments DROP CONSTRAINT IF EXISTS %I', v_con);
  END LOOP;

  -- Drop constraint payment_method lama pada payments agar QRIS selalu diizinkan
  FOR v_con IN
    SELECT conname
    FROM pg_constraint
    WHERE conrelid = 'public.payments'::regclass
      AND contype = 'c'
      AND pg_get_constraintdef(oid) ~* 'payment_method'
  LOOP
    EXECUTE format('ALTER TABLE public.payments DROP CONSTRAINT IF EXISTS %I', v_con);
  END LOOP;
END $$;

ALTER TABLE public.cash_transactions
  ALTER COLUMN status SET DEFAULT 'posted';

ALTER TABLE public.cash_transactions
  ADD CONSTRAINT cash_transactions_status_check
  CHECK (status IN ('posted', 'valid', 'approved', 'pending', 'voided'));

ALTER TABLE public.payments
  ALTER COLUMN status SET DEFAULT 'posted';

ALTER TABLE public.payments
  ADD CONSTRAINT payments_status_check
  CHECK (status IN ('posted', 'valid', 'voided'));

ALTER TABLE public.payments
  ADD CONSTRAINT payments_payment_method_check
  CHECK (payment_method IN ('Tunai', 'Transfer', 'QRIS'));

-- 3. Perbarui RLS INSERT cash_transactions agar mendukung status 'posted' maupun 'valid'
DROP POLICY IF EXISTS "insert_cash_authorized" ON public.cash_transactions;
CREATE POLICY "insert_cash_authorized" ON public.cash_transactions FOR INSERT
  WITH CHECK (
    public.user_has_permission('canCash')
    AND created_by = auth.uid()
    AND status IN ('posted', 'valid', 'voided')
    AND (
      approval_status = 'pending'
      OR (approval_status = 'approved' AND public.user_has_permission('canApprove'))
    )
  );

-- 4. Perbarui RPC record_payment_atomic & record_payments_batch_atomic
--    (cast idempotency_key::TEXT, status 'posted' kompatibel, dan audit_logs aman terhadap tipe entity_id)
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
  v_idemp TEXT := NULLIF(TRIM(COALESCE(p_idempotency_key, '')), '');
BEGIN
  IF NOT public.user_has_permission('canPay') THEN
    RAISE EXCEPTION 'Akses ditolak untuk peran ini';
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

  INSERT INTO public.payments(household_id, amount_received, payment_method, receipt_number, idempotency_key, status, notes, created_by)
  VALUES (p_household_id, v_total_amount, v_method, v_receipt, COALESCE(v_idemp, gen_random_uuid()::TEXT), 'posted', p_notes, auth.uid())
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
    'approval_status', v_approval,
    'idempotent', FALSE
  );
END;
$$;

GRANT EXECUTE ON FUNCTION public.record_payment_atomic(UUID, UUID, BIGINT, TEXT, TEXT, TEXT) TO authenticated;
GRANT EXECUTE ON FUNCTION public.record_payments_batch_atomic(UUID, JSONB, TEXT, TEXT, TEXT) TO authenticated;

COMMIT;
