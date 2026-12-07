-- Run on Supabase/PostgreSQL BEFORE deploying when the prod profile uses ddl-auto=validate.
-- (With ddl-auto=update Hibernate adds these automatically.)

-- 1) Storage location of an ingredient (optional free text, e.g. "ตู้เย็นช่องแช่แข็ง")
ALTER TABLE ingredients ADD COLUMN IF NOT EXISTS storage_location VARCHAR(100);

-- 2) Indexes for GET /api/usage-history (filtered by restaurant / ingredient, newest first)
CREATE INDEX IF NOT EXISTS idx_usage_history_restaurant_performed
    ON usage_history (restaurant_id, performed_at);
CREATE INDEX IF NOT EXISTS idx_usage_history_restaurant_ingredient
    ON usage_history (restaurant_id, ingredient_id, performed_at);
