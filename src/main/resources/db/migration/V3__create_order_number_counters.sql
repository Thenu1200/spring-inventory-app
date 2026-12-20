-- =========================================================
-- V3__create_order_number_counters.sql  受注番号の採番テーブル
--
-- One row per day holding the last order number used that day.
-- OrderNumberGenerator increments it with a single atomic statement inside the
-- order transaction, so two orders placed at the same moment can never get the
-- same number, and a rolled-back order gives its number back (no gaps).
-- =========================================================

CREATE TABLE `order_number_counters` (
  `order_date`   DATE  NOT NULL,
  `last_number`  INT   NOT NULL,

  PRIMARY KEY (`order_date`),
  CONSTRAINT `chk_order_number_counters_last` CHECK (`last_number` >= 1)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_ja_0900_as_cs;

-- Start each day's counter from the orders that already exist (the seed data in V2).
-- ORD-20261201-0001: characters 5-12 are the date, 14 onwards the number.
INSERT INTO `order_number_counters` (`order_date`, `last_number`)
SELECT STR_TO_DATE(SUBSTRING(`order_number`, 5, 8), '%Y%m%d'),
       MAX(CAST(SUBSTRING(`order_number`, 14) AS UNSIGNED))
FROM `orders`
GROUP BY STR_TO_DATE(SUBSTRING(`order_number`, 5, 8), '%Y%m%d');
