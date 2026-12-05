# Phase 04 — Database, RPC Privileges & Financial Integrity

**Status:** `STATIC_REVIEW_PASS` (`OWNER_APPROVAL_REQUIRED` to apply SQL on live Supabase)

## Mandatory 10-Field Progress Report

- **Current phase:** Phase 04 — Supabase SQL Security & Atomic Payment Hardening
- **Current batch:** Batch 2 Complete
- **Completed tasks:**
  - Audited `supabase/migrations/001..004`, `supabase/005..013`, and side branch `origin/fix/security-rpc-privileges-001` (`014_harden_developer_rpc_execute_privileges.sql`).
  - Created `supabase/015_security_and_financial_hardening.sql` (numbered `015` to avoid conflicting with PR #1's `014`):
    - Added `SET search_path = public` to `current_user_role()`.
    - Fixed NULL-unsafe `v_caller_role <> 'developer_admin'` checks in `developer_reset_user_password()` and `developer_reset_monthly_data()` using `IS DISTINCT FROM 'developer_admin'`.
    - Added `FOR UPDATE` locking and `p_amount > 0` guard to `record_payment_atomic()`.
    - Fixed duplicate `due_id` cumulative overpayment bypass and lock ordering in `record_payments_batch_atomic()` by validating every item > 0, aggregating sums per `due_id` in deterministic UUID order, locking `household_dues FOR UPDATE`, and verifying `already_paid + requested_amount <= amount_due`.
    - Revoked `PUBLIC, anon` `EXECUTE` privileges (granting `authenticated`) on operational and developer RPCs, and revoked direct `EXECUTE` on trigger functions (`fn_auto_create_dues_for_new_household`, `fn_sync_audit_logs_timestamp`).
- **Remaining tasks:** Owner review and controlled execution of `014` + `015` against live Supabase project.
- **Failed tests:** None.
- **Blockers:** Live Supabase SQL execution is forbidden without explicit Owner approval (`OWNER_APPROVAL_REQUIRED`).
- **Latest commit SHA:** `3239f30223c2d7a8637f3e4275623653d2c649e2`
- **Changed files:**
  - `supabase/015_security_and_financial_hardening.sql`
- **Test evidence:**
  - SQL syntax, parameter signatures, and privilege statements cross-checked statically against `002_rls.sql`, `005`–`012`, and client RPC calls in `wargakita.html` / `index.html`.
- **Next action:** Surface migration `015` in release readiness checklist for Owner-scheduled DB rollout.
