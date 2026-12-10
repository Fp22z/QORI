SALDO_REGISTRADO_SQL = """
a.opening_balance
    + COALESCE((
        SELECT SUM(CASE WHEN type = 'INCOME' THEN amount ELSE -amount END)
        FROM qori.transactions
        WHERE user_id = a.user_id AND account_id = a.id AND status = 'CONFIRMED'
    ), 0)
    + COALESCE((
        SELECT SUM(CASE WHEN to_account_id = a.id THEN amount ELSE -amount END)
        FROM qori.internal_transfers
        WHERE user_id = a.user_id AND status = 'CONFIRMED'
          AND (from_account_id = a.id OR to_account_id = a.id)
    ), 0)
"""

SALDO_RESERVADO_SQL = """
COALESCE((
        SELECT SUM(amount)
        FROM qori.goal_reservations
        WHERE account_id = a.id AND status = 'ACTIVE'
    ), 0)
"""

SALDO_DISPONIBLE_SQL = f"{SALDO_REGISTRADO_SQL.strip()} - ({SALDO_RESERVADO_SQL})"

AVAILABLE_BALANCE_SQL = f"""
SELECT {SALDO_DISPONIBLE_SQL}
FROM qori.accounts a
WHERE a.id = :account_id AND a.user_id = :user_id AND a.status = 'ACTIVE'
"""
