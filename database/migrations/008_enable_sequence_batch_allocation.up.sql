-- Synchronize and configure sequence increments to 50 for Hibernate batch allocation
SELECT setval('intraday_prices_intraday_price_id_seq', COALESCE((SELECT MAX(intraday_price_id) FROM intraday_prices), 1));
ALTER SEQUENCE intraday_prices_intraday_price_id_seq INCREMENT BY 50;

SELECT setval('live_quotes_live_quote_id_seq', COALESCE((SELECT MAX(live_quote_id) FROM live_quotes), 1));
ALTER SEQUENCE live_quotes_live_quote_id_seq INCREMENT BY 50;

SELECT setval('intraday_indicators_intraday_indicator_id_seq', COALESCE((SELECT MAX(intraday_indicator_id) FROM intraday_indicators), 1));
ALTER SEQUENCE intraday_indicators_intraday_indicator_id_seq INCREMENT BY 50;

SELECT setval('angel_one_scrips_scrip_id_seq', COALESCE((SELECT MAX(scrip_id) FROM angel_one_scrips), 1));
ALTER SEQUENCE angel_one_scrips_scrip_id_seq INCREMENT BY 50;
