BEGIN;

-- Los movimientos nuevos se serializan con el archivado mediante las filas de las cuentas.
CREATE FUNCTION qori.require_active_movement_accounts() RETURNS trigger
LANGUAGE plpgsql AS $$
DECLARE
 account_ids uuid[];
 locked_accounts integer;
BEGIN
 IF TG_TABLE_NAME = 'transactions' THEN
  account_ids := ARRAY[NEW.account_id];
 ELSE
  account_ids := ARRAY[NEW.from_account_id, NEW.to_account_id];
 END IF;

 PERFORM 1
 FROM qori.accounts a
 WHERE a.user_id = NEW.user_id AND a.id = ANY(account_ids) AND a.status = 'ACTIVE'
 ORDER BY a.id
 FOR UPDATE;
 GET DIAGNOSTICS locked_accounts = ROW_COUNT;

 IF locked_accounts <> cardinality(account_ids) THEN
  RAISE EXCEPTION 'El movimiento requiere cuentas activas del titular.'
   USING ERRCODE = '23514';
 END IF;

 RETURN NEW;
END;
$$;

CREATE TRIGGER active_accounts_for_new_transactions
 BEFORE INSERT ON qori.transactions
 FOR EACH ROW EXECUTE FUNCTION qori.require_active_movement_accounts();

CREATE TRIGGER active_accounts_for_new_transfers
 BEFORE INSERT ON qori.internal_transfers
 FOR EACH ROW EXECUTE FUNCTION qori.require_active_movement_accounts();

COMMIT;
