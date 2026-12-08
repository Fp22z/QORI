-- Auditoría de solo lectura. Cada fila identifica un presupuesto general con exceso.
SELECT g.id AS presupuesto_general_id, g.user_id, g.category_id, g.month_start, g.currency,
       g.amount AS limite_general, sum(e.amount) AS suma_especificos,
       sum(e.amount) - g.amount AS exceso
FROM qori.budgets AS g
JOIN qori.budgets AS e
  ON e.user_id = g.user_id AND e.category_id = g.category_id
 AND e.month_start = g.month_start AND e.currency = g.currency
 AND e.account_id IS NOT NULL AND e.status = 'ACTIVE'
WHERE g.account_id IS NULL AND g.category_id IS NOT NULL AND g.status = 'ACTIVE'
GROUP BY g.id, g.user_id, g.category_id, g.month_start, g.currency, g.amount
HAVING sum(e.amount) > CAST(g.amount AS numeric)
ORDER BY exceso DESC, g.id;
