-- =====================================================================
-- V4: 備考 (note) on stock movements
--
-- 入荷 (receiving) records a delivery slip number or supplier; 棚卸調整 (stock-count
-- adjustment) records WHY the count differed (破損, 紛失, 数え間違い ...).
-- Optional, so existing rows simply get NULL.
--
-- A new migration, never an edit to V1: Flyway keeps a checksum of every applied
-- script, and every database that already ran V1 must reach the same final state.
-- =====================================================================

ALTER TABLE `stock_movements`
  ADD COLUMN `note` VARCHAR(200) NULL AFTER `order_id`;
