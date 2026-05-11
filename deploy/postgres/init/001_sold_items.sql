CREATE TABLE IF NOT EXISTS sold_items (
    external_id TEXT PRIMARY KEY,
    source_url TEXT NOT NULL,
    sale_type TEXT,
    address TEXT NOT NULL,
    object_type TEXT,
    area TEXT,
    municipality TEXT NOT NULL,
    sold_price_sek BIGINT NOT NULL,
    asking_price_sek BIGINT,
    price_change_sek BIGINT,
    price_change_percent NUMERIC,
    sold_date DATE NOT NULL,
    living_area_sqm NUMERIC,
    rooms NUMERIC,
    monthly_fee_sek BIGINT,
    operating_cost_sek_per_month BIGINT,
    build_year INTEGER,
    floor NUMERIC,
    apartment_number TEXT,
    days_for_sale INTEGER,
    price_per_sqm_sek BIGINT,
    tenure TEXT,
    features TEXT[] NOT NULL DEFAULT '{}',
    location_path TEXT[] NOT NULL DEFAULT '{}',
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS sold_items_sold_date_idx ON sold_items (sold_date DESC);
CREATE INDEX IF NOT EXISTS sold_items_area_idx ON sold_items (area);
CREATE INDEX IF NOT EXISTS sold_items_price_per_sqm_idx ON sold_items (price_per_sqm_sek);
