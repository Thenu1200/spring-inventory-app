CREATE TABLE `categories` (
  `id`              INT          NOT NULL AUTO_INCREMENT,
  `name`            VARCHAR(50)  NOT NULL,

  PRIMARY KEY (`id`),
  CONSTRAINT `uq_categories_name`  UNIQUE (`name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_ja_0900_as_cs;

CREATE TABLE `products` (
  `id`              INT          NOT NULL AUTO_INCREMENT,
  `sku`             VARCHAR(30)  NOT NULL,
  `name`            VARCHAR(100) NOT NULL,
  `name_kana`       VARCHAR(200) NOT NULL,
  `category_id`     INT          NOT NULL,
  `unit_price`      INT          NOT NULL,
  `tax_rate`        TINYINT      NOT NULL DEFAULT 10,
  `stock_quantity`  INT          NOT NULL DEFAULT 0,
  `reorder_level`   INT          NOT NULL DEFAULT 0,
  `is_active`       BOOLEAN      NOT NULL DEFAULT TRUE,
  `created_at`      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at`      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,

  PRIMARY KEY (`id`),
  CONSTRAINT `uq_products_sku`       UNIQUE (`sku`),
  CONSTRAINT `fk_products_category`  FOREIGN KEY (`category_id`)
                                     REFERENCES `categories` (`id`) ON DELETE RESTRICT,
  CONSTRAINT `chk_products_price`    CHECK (`unit_price` >= 0),
  CONSTRAINT `chk_products_tax`      CHECK (`tax_rate` IN (8, 10)),
  CONSTRAINT `chk_products_stock`    CHECK (`stock_quantity` >= 0),
  CONSTRAINT `chk_products_reorder`  CHECK (`reorder_level` >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_ja_0900_as_cs;

CREATE TABLE `customers` (
  `id`                      INT           NOT NULL AUTO_INCREMENT,
  `customer_code`           VARCHAR(20)   NOT NULL,
  `company_name`            VARCHAR(100)  NOT NULL,
  `company_name_kana`       VARCHAR(200)  NOT NULL,
  `department`              VARCHAR(100),
  `contact_last_name`       VARCHAR(50)   NOT NULL,
  `contact_first_name`      VARCHAR(50)   NOT NULL,
  `contact_last_name_kana`  VARCHAR(50)   NOT NULL,
  `contact_first_name_kana` VARCHAR(50)   NOT NULL,
  `postal_code`             CHAR(8)       NOT NULL,
  `prefecture`              VARCHAR(10)   NOT NULL,
  `city`                    VARCHAR(100)  NOT NULL,
  `address_line`            VARCHAR(200)  NOT NULL,
  `building`                VARCHAR(100),
  `phone`                   VARCHAR(20)   NOT NULL,
  `email`                   VARCHAR(255)  NOT NULL,
  `is_active`               BOOLEAN       NOT NULL DEFAULT TRUE,
  `created_at`              DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at`              DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,

  PRIMARY KEY (`id`),
  CONSTRAINT `uq_customers_customer_code`  UNIQUE (`customer_code`),
  INDEX `idx_customers_company_kana` (`company_name_kana`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_ja_0900_as_cs;

CREATE TABLE `orders` (
  `id`                      INT           NOT NULL AUTO_INCREMENT,
  `order_number`            VARCHAR(20)   NOT NULL,
  `customer_id`             INT           NOT NULL,
  `order_date`              DATETIME      NOT NULL,
  `status`                  VARCHAR(20)   NOT NULL,
  `subtotal`                INT           NOT NULL,
  `tax_amount`              INT           NOT NULL,
  `total`                   INT           NOT NULL,
  `ship_postal_code`        CHAR(8)       NOT NULL,
  `ship_prefecture`         VARCHAR(10)   NOT NULL,
  `ship_city`               VARCHAR(100)  NOT NULL,
  `ship_address_line`       VARCHAR(200)  NOT NULL,
  `ship_building`           VARCHAR(100),
  `ship_contact_name`       VARCHAR(100),
  `customer_po_number`      VARCHAR(50),
  `requested_delivery_date` DATE,
  `created_at`              DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at`              DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,

  PRIMARY KEY (`id`),
  CONSTRAINT `uq_orders_order_number`  UNIQUE (`order_number`),
  CONSTRAINT `fk_orders_customer`      FOREIGN KEY (`customer_id`)
                                       REFERENCES `customers` (`id`) ON DELETE RESTRICT,
  CONSTRAINT `chk_orders_status`       CHECK (`status` IN ('RECEIVED', 'SHIPPED', 'CANCELLED')),
  CONSTRAINT `chk_orders_amounts`      CHECK (`subtotal` >= 0 AND `tax_amount` >= 0),
  CONSTRAINT `chk_orders_total`        CHECK (`total` = `subtotal` + `tax_amount`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_ja_0900_as_cs;

CREATE TABLE `order_items` (
  `id`              INT          NOT NULL AUTO_INCREMENT,
  `order_id`        INT          NOT NULL,
  `product_id`      INT          NOT NULL,
  `quantity`        INT          NOT NULL,
  `unit_price`      INT          NOT NULL,
  `tax_rate`        TINYINT      NOT NULL,

  PRIMARY KEY (`id`),
  CONSTRAINT `uq_order_items_order_product`  UNIQUE (`order_id`, `product_id`),
  CONSTRAINT `fk_order_items_order`          FOREIGN KEY (`order_id`)
                                             REFERENCES `orders` (`id`) ON DELETE CASCADE,
  CONSTRAINT `fk_order_items_product`        FOREIGN KEY (`product_id`)
                                             REFERENCES `products` (`id`) ON DELETE RESTRICT,
  CONSTRAINT `chk_order_items_quantity`      CHECK (`quantity` > 0),
  CONSTRAINT `chk_order_items_price`         CHECK (`unit_price` >= 0),
  CONSTRAINT `chk_order_items_tax`           CHECK (`tax_rate` IN (8, 10))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_ja_0900_as_cs;

CREATE TABLE `stock_movements` (
  `id`              INT          NOT NULL AUTO_INCREMENT,
  `product_id`      INT          NOT NULL,
  `change_qty`      INT          NOT NULL,
  `reason`          VARCHAR(20)  NOT NULL,
  `order_id`        INT,
  `created_at`      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,

  PRIMARY KEY (`id`),
  CONSTRAINT `fk_stock_movements_product`  FOREIGN KEY (`product_id`)
                                           REFERENCES `products` (`id`) ON DELETE RESTRICT,
  CONSTRAINT `fk_stock_movements_order`    FOREIGN KEY (`order_id`)
                                           REFERENCES `orders` (`id`) ON DELETE RESTRICT,
  CONSTRAINT `chk_stock_movements_qty`     CHECK (`change_qty` <> 0),
  CONSTRAINT `chk_stock_movements_reason`  CHECK (`reason` IN ('PURCHASE', 'ORDER', 'ADJUST', 'CANCEL'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_ja_0900_as_cs;
