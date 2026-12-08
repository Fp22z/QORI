-- Restablece los índices de 002 y 004.
-- Si hay duplicados históricos, se cancela toda la reversión. No se corrigen ni borran filas.
BEGIN;

DROP INDEX qori.budgets_general;
DROP INDEX qori.budgets_category_all_accounts;
DROP INDEX qori.budgets_category_by_account;

CREATE UNIQUE INDEX budgets_general
    ON qori.budgets (user_id, month_start, currency)
    WHERE category_id IS NULL;

CREATE UNIQUE INDEX budgets_category_all_accounts
    ON qori.budgets (user_id, month_start, currency, category_id)
    WHERE category_id IS NOT NULL AND account_id IS NULL;

CREATE UNIQUE INDEX budgets_category_by_account
    ON qori.budgets (user_id, month_start, currency, category_id, account_id)
    WHERE account_id IS NOT NULL;

COMMIT;
