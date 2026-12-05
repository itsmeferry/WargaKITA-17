-- WargaKITA 17 — Migration 014
-- Harden EXECUTE privileges for SECURITY DEFINER developer account RPCs.
-- Safe to run on an existing project: privilege changes only; no table data is modified.
BEGIN;

REVOKE ALL ON FUNCTION public.developer_list_users() FROM PUBLIC;
REVOKE ALL ON FUNCTION public.developer_list_users() FROM anon;
GRANT EXECUTE ON FUNCTION public.developer_list_users() TO authenticated;

REVOKE ALL ON FUNCTION public.developer_create_user(text, text, text, text, jsonb) FROM PUBLIC;
REVOKE ALL ON FUNCTION public.developer_create_user(text, text, text, text, jsonb) FROM anon;
GRANT EXECUTE ON FUNCTION public.developer_create_user(text, text, text, text, jsonb) TO authenticated;

REVOKE ALL ON FUNCTION public.developer_update_user(uuid, text, text, text, text, jsonb) FROM PUBLIC;
REVOKE ALL ON FUNCTION public.developer_update_user(uuid, text, text, text, text, jsonb) FROM anon;
GRANT EXECUTE ON FUNCTION public.developer_update_user(uuid, text, text, text, text, jsonb) TO authenticated;

REVOKE ALL ON FUNCTION public.developer_delete_user(uuid) FROM PUBLIC;
REVOKE ALL ON FUNCTION public.developer_delete_user(uuid) FROM anon;
GRANT EXECUTE ON FUNCTION public.developer_delete_user(uuid) TO authenticated;

COMMIT;
