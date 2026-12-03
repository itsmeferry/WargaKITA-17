-- ============================================================================
-- WargaKITA RT 17 / RW 03 Kebonagung
-- Migration 013: Perbaikan kolom extra NOT NULL tanpa default (mis. request_fingerprint)
--                pada payments, payment_allocations, cash_transactions, & audit_logs
-- Jalankan di Supabase SQL Editor (aman dijalankan berulang / idempotent)
-- ============================================================================
BEGIN;

CREATE EXTENSION IF NOT EXISTS pgcrypto;

-- 1. Pastikan request_fingerprint (bila ada di tabel manapun) memiliki default unik & tidak memblokir INSERT
DO $$
DECLARE
  r RECORD;
  v_def TEXT;
BEGIN
  FOR r IN
    SELECT table_name, column_name, data_type, is_nullable, column_default
    FROM information_schema.columns
    WHERE table_schema = 'public'
      AND table_name IN (
        'payments',
        'payment_allocations',
        'cash_transactions',
        'household_dues',
        'households',
        'residents',
        'community_events',
        'audit_logs'
      )
      AND (
        column_name IN ('request_fingerprint', 'idempotency_key')
        OR (
          is_nullable = 'NO'
          AND column_default IS NULL
          AND column_name NOT IN (
            -- Kolom inti standar yang wajib diisi aplikasi/RPC
            'id', 'household_id', 'fee_category_id', 'period_month', 'period_year', 'amount_due',
            'payment_id', 'household_due_id', 'amount_allocated',
            'amount_received', 'payment_method', 'receipt_number', 'created_by',
            'transaction_type', 'category', 'description', 'amount', 'reference_number',
            'full_name', 'address', 'residence_status',
            'title', 'event_date',
            'action', 'entity_type', 'status', 'approval_status'
          )
        )
      )
  LOOP
    -- Lepaskan NOT NULL untuk kolom ekstra agar INSERT aman dari aplikasi/RPC
    IF r.is_nullable = 'NO' AND r.column_name <> 'idempotency_key' THEN
      EXECUTE format('ALTER TABLE public.%I ALTER COLUMN %I DROP NOT NULL', r.table_name, r.column_name);
    END IF;

    -- Khusus cash_transactions.idempotency_key biarkan nullable karena transaksi dari pembayaran iuran tidak selalu mengisinya
    IF r.table_name = 'cash_transactions' AND r.column_name = 'idempotency_key' AND r.is_nullable = 'NO' THEN
      EXECUTE 'ALTER TABLE public.cash_transactions ALTER COLUMN idempotency_key DROP NOT NULL';
    END IF;

    -- Jika kolom ekstra belum punya DEFAULT, berikan default aman (UUID unik untuk teks/uuid agar lolos UNIQUE index)
    IF r.column_default IS NULL THEN
      v_def := NULL;
      IF r.data_type = 'uuid' THEN
        v_def := 'gen_random_uuid()';
      ELSIF r.data_type IN ('text', 'character varying', 'character') THEN
        IF r.column_name IN ('request_fingerprint', 'idempotency_key') THEN
          v_def := 'gen_random_uuid()::TEXT';
        ELSIF r.column_name = 'status' THEN
          v_def := quote_literal('posted');
        ELSE
          v_def := 'gen_random_uuid()::TEXT';
        END IF;
      ELSIF r.data_type IN ('integer', 'bigint', 'smallint', 'numeric') THEN
        v_def := '0';
      ELSIF r.data_type = 'boolean' THEN
        v_def := 'FALSE';
      ELSIF r.data_type = 'jsonb' THEN
        v_def := quote_literal('{}') || '::jsonb';
      ELSIF r.data_type = 'json' THEN
        v_def := quote_literal('{}') || '::json';
      ELSIF r.data_type LIKE 'timestamp%' THEN
        v_def := 'NOW()';
      ELSIF r.data_type = 'date' THEN
        v_def := 'CURRENT_DATE';
      END IF;

      IF v_def IS NOT NULL THEN
        EXECUTE format('ALTER TABLE public.%I ALTER COLUMN %I SET DEFAULT %s', r.table_name, r.column_name, v_def);
      END IF;
    END IF;
  END LOOP;
END $$;

-- 2. Pastikan payment_method pada cash_transactions mengizinkan QRIS maupun NULL
DO $$
DECLARE
  v_con TEXT;
BEGIN
  FOR v_con IN
    SELECT conname
    FROM pg_constraint
    WHERE conrelid = 'public.cash_transactions'::regclass
      AND contype = 'c'
      AND pg_get_constraintdef(oid) ~* 'payment_method'
  LOOP
    EXECUTE format('ALTER TABLE public.cash_transactions DROP CONSTRAINT IF EXISTS %I', v_con);
  END LOOP;
END $$;

ALTER TABLE public.cash_transactions
  ADD CONSTRAINT cash_transactions_payment_method_check
  CHECK (payment_method IS NULL OR payment_method IN ('Tunai', 'Transfer', 'QRIS')) NOT VALID;

-- 3. Isi request_fingerprint yang masih kosong/NULL di payments jika kolomnya ada
DO $$
DECLARE
  v_rf_type TEXT;
BEGIN
  SELECT data_type INTO v_rf_type
  FROM information_schema.columns
  WHERE table_schema = 'public' AND table_name = 'payments' AND column_name = 'request_fingerprint';

  IF v_rf_type = 'uuid' THEN
    EXECUTE 'UPDATE public.payments SET request_fingerprint = gen_random_uuid() WHERE request_fingerprint IS NULL';
  ELSIF v_rf_type IS NOT NULL THEN
    EXECUTE 'UPDATE public.payments SET request_fingerprint = gen_random_uuid()::TEXT WHERE request_fingerprint IS NULL OR TRIM(request_fingerprint::TEXT) = ''''';
  END IF;
END $$;

NOTIFY pgrst, 'reload schema';

COMMIT;
