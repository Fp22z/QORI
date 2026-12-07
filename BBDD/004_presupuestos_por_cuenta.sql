-- Aplicar después de 002 y 003, antes de desplegar el backend de HU21.
BEGIN;

ALTER TABLE qori.budgets
    ADD COLUMN account_id uuid,
    ADD CONSTRAINT budgets_account_owner_fkey
        FOREIGN KEY (account_id, user_id) REFERENCES qori.accounts (id, user_id),
    ADD CONSTRAINT budgets_account_requires_category
        CHECK (account_id IS NULL OR category_id IS NOT NULL);

CREATE UNIQUE INDEX budgets_category_all_accounts
    ON qori.budgets (user_id, month_start, currency, category_id)
    WHERE category_id IS NOT NULL AND account_id IS NULL;

CREATE UNIQUE INDEX budgets_category_by_account
    ON qori.budgets (user_id, month_start, currency, category_id, account_id)
    WHERE account_id IS NOT NULL;

-- Se conserva budgets_general para los presupuestos históricos sin categoría.
DROP INDEX qori.budgets_category;

COMMIT;
