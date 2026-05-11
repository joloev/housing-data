package com.housingdata.collector.repository;

import com.housingdata.collector.model.SoldItem;
import java.sql.Connection;
import java.sql.Date;
import java.sql.DriverManager;
import java.sql.Array;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

public final class JdbcSoldItemRepository implements SoldItemRepository {
    private static final int SCHEMA_INIT_ATTEMPTS = 30;
    private static final long SCHEMA_INIT_RETRY_DELAY_MILLIS = 1_000;

    private final String databaseUrl;
    private final Properties connectionProperties;

    public JdbcSoldItemRepository(String databaseUrl, String databaseUser, String databasePassword) {
        this.databaseUrl = databaseUrl;
        this.connectionProperties = new Properties();
        if (!databaseUser.isBlank()) {
            this.connectionProperties.setProperty("user", databaseUser);
        }
        if (!databasePassword.isBlank()) {
            this.connectionProperties.setProperty("password", databasePassword);
        }
        initializeSchema();
    }

    @Override
    public int saveAll(List<SoldItem> items) {
        if (items.isEmpty()) {
            return 0;
        }

        String sql = """
                INSERT INTO sold_items (
                    external_id,
                    source_url,
                    sale_type,
                    address,
                    object_type,
                    area,
                    municipality,
                    sold_price_sek,
                    asking_price_sek,
                    price_change_sek,
                    price_change_percent,
                    sold_date,
                    living_area_sqm,
                    rooms,
                    monthly_fee_sek,
                    operating_cost_sek_per_month,
                    build_year,
                    floor,
                    apartment_number,
                    days_for_sale,
                    price_per_sqm_sek,
                    tenure,
                    features,
                    location_path
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (external_id) DO NOTHING
                """;
        try (Connection connection = openConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {
            for (SoldItem item : items) {
                statement.setString(1, item.externalId());
                statement.setString(2, item.sourceUrl());
                statement.setString(3, item.saleType());
                statement.setString(4, item.address());
                statement.setString(5, item.objectType());
                statement.setString(6, item.area());
                statement.setString(7, item.municipality());
                statement.setLong(8, item.soldPriceSek());
                setLong(statement, 9, item.askingPriceSek());
                setLong(statement, 10, item.priceChangeSek());
                setDouble(statement, 11, item.priceChangePercent());
                statement.setDate(12, Date.valueOf(item.soldDate()));
                setDouble(statement, 13, item.livingAreaSqm());
                setDouble(statement, 14, item.rooms());
                setLong(statement, 15, item.monthlyFeeSek());
                setLong(statement, 16, item.operatingCostSekPerMonth());
                setInteger(statement, 17, item.buildYear());
                setDouble(statement, 18, item.floor());
                statement.setString(19, item.apartmentNumber());
                setInteger(statement, 20, item.daysForSale());
                setLong(statement, 21, item.pricePerSqmSek());
                statement.setString(22, item.tenure());
                setTextArray(connection, statement, 23, item.features());
                setTextArray(connection, statement, 24, item.locationPath());
                statement.addBatch();
            }

            int inserted = 0;
            for (int count : statement.executeBatch()) {
                if (count > 0) {
                    inserted += count;
                }
            }
            return inserted;
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to save sold items to PostgreSQL", e);
        }
    }

    @Override
    public List<SoldItem> findAll() {
        String sql = """
                SELECT
                    external_id,
                    source_url,
                    sale_type,
                    address,
                    object_type,
                    area,
                    municipality,
                    sold_price_sek,
                    asking_price_sek,
                    price_change_sek,
                    price_change_percent,
                    sold_date,
                    living_area_sqm,
                    rooms,
                    monthly_fee_sek,
                    operating_cost_sek_per_month,
                    build_year,
                    floor,
                    apartment_number,
                    days_for_sale,
                    price_per_sqm_sek,
                    tenure,
                    features,
                    location_path
                FROM sold_items
                ORDER BY sold_date DESC, external_id
                """;
        try (Connection connection = openConnection();
                PreparedStatement statement = connection.prepareStatement(sql);
                ResultSet resultSet = statement.executeQuery()) {
            List<SoldItem> items = new ArrayList<>();
            while (resultSet.next()) {
                items.add(new SoldItem(
                        resultSet.getString("external_id"),
                        resultSet.getString("source_url"),
                        resultSet.getString("sale_type"),
                        resultSet.getString("address"),
                        resultSet.getString("object_type"),
                        resultSet.getString("area"),
                        resultSet.getString("municipality"),
                        resultSet.getLong("sold_price_sek"),
                        nullableLong(resultSet, "asking_price_sek"),
                        nullableLong(resultSet, "price_change_sek"),
                        nullableDouble(resultSet, "price_change_percent"),
                        resultSet.getDate("sold_date").toLocalDate(),
                        nullableDouble(resultSet, "living_area_sqm"),
                        nullableDouble(resultSet, "rooms"),
                        nullableLong(resultSet, "monthly_fee_sek"),
                        nullableLong(resultSet, "operating_cost_sek_per_month"),
                        nullableInteger(resultSet, "build_year"),
                        nullableDouble(resultSet, "floor"),
                        resultSet.getString("apartment_number"),
                        nullableInteger(resultSet, "days_for_sale"),
                        nullableLong(resultSet, "price_per_sqm_sek"),
                        resultSet.getString("tenure"),
                        textArray(resultSet, "features"),
                        textArray(resultSet, "location_path")));
            }
            return items;
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to read sold items from PostgreSQL", e);
        }
    }

    private void initializeSchema() {
        String sql = """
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
                )
                """;
        try (Connection connection = openConnectionWithRetry();
                Statement statement = connection.createStatement()) {
            statement.execute(sql);
            addMissingColumns(statement);
            statement.execute("CREATE INDEX IF NOT EXISTS sold_items_sold_date_idx ON sold_items (sold_date DESC)");
            statement.execute("CREATE INDEX IF NOT EXISTS sold_items_area_idx ON sold_items (area)");
            statement.execute("CREATE INDEX IF NOT EXISTS sold_items_price_per_sqm_idx ON sold_items (price_per_sqm_sek)");
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to initialize PostgreSQL schema", e);
        }
    }

    private void addMissingColumns(Statement statement) throws SQLException {
        statement.execute("ALTER TABLE sold_items ADD COLUMN IF NOT EXISTS sale_type TEXT");
        statement.execute("ALTER TABLE sold_items ADD COLUMN IF NOT EXISTS object_type TEXT");
        statement.execute("ALTER TABLE sold_items ADD COLUMN IF NOT EXISTS area TEXT");
        statement.execute("ALTER TABLE sold_items ADD COLUMN IF NOT EXISTS asking_price_sek BIGINT");
        statement.execute("ALTER TABLE sold_items ADD COLUMN IF NOT EXISTS price_change_sek BIGINT");
        statement.execute("ALTER TABLE sold_items ADD COLUMN IF NOT EXISTS price_change_percent NUMERIC");
        statement.execute("ALTER TABLE sold_items ADD COLUMN IF NOT EXISTS living_area_sqm NUMERIC");
        statement.execute("ALTER TABLE sold_items ADD COLUMN IF NOT EXISTS rooms NUMERIC");
        statement.execute("ALTER TABLE sold_items ADD COLUMN IF NOT EXISTS monthly_fee_sek BIGINT");
        statement.execute("ALTER TABLE sold_items ADD COLUMN IF NOT EXISTS operating_cost_sek_per_month BIGINT");
        statement.execute("ALTER TABLE sold_items ADD COLUMN IF NOT EXISTS build_year INTEGER");
        statement.execute("ALTER TABLE sold_items ADD COLUMN IF NOT EXISTS floor NUMERIC");
        statement.execute("ALTER TABLE sold_items ADD COLUMN IF NOT EXISTS apartment_number TEXT");
        statement.execute("ALTER TABLE sold_items ADD COLUMN IF NOT EXISTS days_for_sale INTEGER");
        statement.execute("ALTER TABLE sold_items ADD COLUMN IF NOT EXISTS price_per_sqm_sek BIGINT");
        statement.execute("ALTER TABLE sold_items ADD COLUMN IF NOT EXISTS tenure TEXT");
        statement.execute("ALTER TABLE sold_items ADD COLUMN IF NOT EXISTS features TEXT[] NOT NULL DEFAULT '{}'");
        statement.execute("ALTER TABLE sold_items ADD COLUMN IF NOT EXISTS location_path TEXT[] NOT NULL DEFAULT '{}'");
    }

    private Connection openConnectionWithRetry() throws SQLException {
        SQLException lastException = null;
        for (int attempt = 1; attempt <= SCHEMA_INIT_ATTEMPTS; attempt++) {
            try {
                return openConnection();
            } catch (SQLException e) {
                lastException = e;
                if (attempt == SCHEMA_INIT_ATTEMPTS) {
                    break;
                }
                sleepBeforeRetry();
            }
        }
        throw lastException;
    }

    private Connection openConnection() throws SQLException {
        return DriverManager.getConnection(databaseUrl, connectionProperties);
    }

    private void setLong(PreparedStatement statement, int index, Long value) throws SQLException {
        if (value == null) {
            statement.setObject(index, null);
        } else {
            statement.setLong(index, value);
        }
    }

    private void setInteger(PreparedStatement statement, int index, Integer value) throws SQLException {
        if (value == null) {
            statement.setObject(index, null);
        } else {
            statement.setInt(index, value);
        }
    }

    private void setDouble(PreparedStatement statement, int index, Double value) throws SQLException {
        if (value == null) {
            statement.setObject(index, null);
        } else {
            statement.setDouble(index, value);
        }
    }

    private void setTextArray(Connection connection, PreparedStatement statement, int index, List<String> values) throws SQLException {
        List<String> safeValues = values == null ? List.of() : values;
        Array array = connection.createArrayOf("text", safeValues.toArray(String[]::new));
        statement.setArray(index, array);
    }

    private Long nullableLong(ResultSet resultSet, String column) throws SQLException {
        long value = resultSet.getLong(column);
        if (resultSet.wasNull()) {
            return null;
        }
        return value;
    }

    private Integer nullableInteger(ResultSet resultSet, String column) throws SQLException {
        int value = resultSet.getInt(column);
        if (resultSet.wasNull()) {
            return null;
        }
        return value;
    }

    private Double nullableDouble(ResultSet resultSet, String column) throws SQLException {
        double value = resultSet.getDouble(column);
        if (resultSet.wasNull()) {
            return null;
        }
        return value;
    }

    private List<String> textArray(ResultSet resultSet, String column) throws SQLException {
        Array array = resultSet.getArray(column);
        if (array == null) {
            return List.of();
        }
        String[] values = (String[]) array.getArray();
        return List.of(values);
    }

    private void sleepBeforeRetry() {
        try {
            Thread.sleep(SCHEMA_INIT_RETRY_DELAY_MILLIS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for PostgreSQL", e);
        }
    }
}
