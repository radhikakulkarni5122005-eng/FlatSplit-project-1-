-- =====================================================================
--  FlatSplit - Utility Bill Splitter for Flatmates
--  MySQL 8 database script  (Student USN: 2JR24CS072)
--
--  PART 1  Create the database and the 4 tables
--  PART 2  Sample data (optional: skip it if you already have your own data)
--  PART 3  The SQL queries the Java application runs through JDBC
--  PART 4  Demonstration queries to show the examiner
--
--  Run it:  mysql -u root -p < flatsplit_database.sql
--  (run it on an empty database; it creates "bill_splitter" if missing)
-- =====================================================================

CREATE DATABASE IF NOT EXISTS bill_splitter;
USE bill_splitter;

-- ---------------------------------------------------------------------
-- PART 1: TABLES
-- ---------------------------------------------------------------------

-- 1) flatmate: the people who share the flat.
--    "active" = 0 means the person was removed (soft delete), so old bills stay correct.
CREATE TABLE IF NOT EXISTS flatmate (
  id      INT AUTO_INCREMENT PRIMARY KEY,
  name    VARCHAR(60)  NOT NULL,
  email   VARCHAR(120) NOT NULL UNIQUE,
  active  TINYINT(1)   NOT NULL DEFAULT 1
);

-- 2) bill: one row per bill (rent, electricity, water ...).
--    Money uses DECIMAL (never FLOAT) so there are no rounding errors.
CREATE TABLE IF NOT EXISTS bill (
  id          INT AUTO_INCREMENT PRIMARY KEY,
  title       VARCHAR(100) NOT NULL,
  category    ENUM('RENT','ELECTRICITY','WATER','GAS','INTERNET','GROCERIES','OTHER') NOT NULL,
  total       DECIMAL(10,2) NOT NULL CHECK (total > 0),
  paid_by     INT NOT NULL,                       -- who paid the bill
  bill_date   DATE NOT NULL,
  split_type  ENUM('EQUAL','WEIGHTED') NOT NULL,
  CONSTRAINT fk_bill_payer FOREIGN KEY (paid_by) REFERENCES flatmate(id)
);

-- 3) bill_share: how much each flatmate has to pay for each bill.
--    Deleting a bill automatically deletes its shares (ON DELETE CASCADE).
CREATE TABLE IF NOT EXISTS bill_share (
  id           INT AUTO_INCREMENT PRIMARY KEY,
  bill_id      INT NOT NULL,
  flatmate_id  INT NOT NULL,
  weight       DECIMAL(6,2)  NOT NULL,
  amount       DECIMAL(10,2) NOT NULL,
  UNIQUE KEY uq_bill_person (bill_id, flatmate_id),   -- one share per person per bill
  CONSTRAINT fk_share_bill     FOREIGN KEY (bill_id)     REFERENCES bill(id) ON DELETE CASCADE,
  CONSTRAINT fk_share_flatmate FOREIGN KEY (flatmate_id) REFERENCES flatmate(id)
);

-- 4) settlement: money one flatmate has paid back to another.
CREATE TABLE IF NOT EXISTS settlement (
  id          INT AUTO_INCREMENT PRIMARY KEY,
  from_id     INT NOT NULL,                       -- who paid
  to_id       INT NOT NULL,                       -- who received
  amount      DECIMAL(10,2) NOT NULL CHECK (amount > 0),
  settled_on  DATE NOT NULL,
  CONSTRAINT fk_set_from FOREIGN KEY (from_id) REFERENCES flatmate(id),
  CONSTRAINT fk_set_to   FOREIGN KEY (to_id)   REFERENCES flatmate(id)
);

-- ---------------------------------------------------------------------
-- PART 2: SAMPLE DATA (created by the application itself: 4 flatmates,
--         5 bills with their shares, and one payment)
-- ---------------------------------------------------------------------
INSERT INTO flatmate VALUES (1,'Aarav','aarav@flat.in',1);
INSERT INTO flatmate VALUES (2,'Meera','meera@flat.in',1);
INSERT INTO flatmate VALUES (3,'Dev','dev@flat.in',1);
INSERT INTO flatmate VALUES (4,'Isha','isha@flat.in',1);
INSERT INTO bill VALUES (1,'Monthly rent','RENT',48000.00,1,'2026-12-01','EQUAL');
INSERT INTO bill VALUES (2,'BESCOM electricity','ELECTRICITY',3240.50,2,'2026-12-05','WEIGHTED');
INSERT INTO bill VALUES (3,'ACT Fibernet Wi-Fi','INTERNET',1179.00,3,'2026-12-07','EQUAL');
INSERT INTO bill VALUES (4,'Water bill','WATER',640.00,4,'2026-12-08','EQUAL');
INSERT INTO bill VALUES (5,'LPG cylinder','GAS',1100.00,1,'2026-12-11','EQUAL');
INSERT INTO bill_share VALUES (1,1,1,1.00,12000.00);
INSERT INTO bill_share VALUES (2,1,2,1.00,12000.00);
INSERT INTO bill_share VALUES (3,1,3,1.00,12000.00);
INSERT INTO bill_share VALUES (4,1,4,1.00,12000.00);
INSERT INTO bill_share VALUES (5,2,1,30.00,883.78);
INSERT INTO bill_share VALUES (6,2,2,30.00,883.77);
INSERT INTO bill_share VALUES (7,2,3,20.00,589.18);
INSERT INTO bill_share VALUES (8,2,4,30.00,883.77);
INSERT INTO bill_share VALUES (9,3,1,1.00,294.75);
INSERT INTO bill_share VALUES (10,3,2,1.00,294.75);
INSERT INTO bill_share VALUES (11,3,3,1.00,294.75);
INSERT INTO bill_share VALUES (12,3,4,1.00,294.75);
INSERT INTO bill_share VALUES (13,4,1,1.00,160.00);
INSERT INTO bill_share VALUES (14,4,2,1.00,160.00);
INSERT INTO bill_share VALUES (15,4,3,1.00,160.00);
INSERT INTO bill_share VALUES (16,4,4,1.00,160.00);
INSERT INTO bill_share VALUES (17,5,1,1.00,366.67);
INSERT INTO bill_share VALUES (18,5,2,1.00,366.67);
INSERT INTO bill_share VALUES (19,5,4,1.00,366.66);
INSERT INTO settlement VALUES (1,4,1,5000.00,'2026-12-15');

-- ---------------------------------------------------------------------
-- PART 3: QUERIES USED BY THE JAVA APPLICATION (JDBC PreparedStatements)
--         In Java the values are "?" placeholders; here sample values are used.
-- ---------------------------------------------------------------------

-- [FlatmateDao.add]  CREATE: add a flatmate
-- INSERT INTO flatmate(name, email) VALUES ('Kiran', 'kiran@flat.in');

-- CRUD AT A GLANCE (what the examiner asks to see)
--   CREATE  INSERT INTO flatmate / bill / bill_share / settlement   (add flatmate, add bill, record payment)
--   READ    SELECT ... (dashboard, balances, bills, payment history, search)
--   UPDATE  UPDATE flatmate ... / UPDATE bill ... + new shares      (Edit flatmate, Edit bill)
--   DELETE  DELETE FROM bill / settlement                           (delete bill, undo payment, reset)

-- [FlatmateDao.listActive]  READ: list the flatmates
SELECT id, name, email FROM flatmate WHERE active = 1 ORDER BY id;

-- [FlatmateDao.update]  UPDATE: the "Edit" button on a flatmate (name and email)
-- UPDATE flatmate SET name = 'Devraj', email = 'devraj@flat.in' WHERE id = 3 AND active = 1;

-- [FlatmateDao.deactivate]  UPDATE: remove a flatmate (soft delete)
-- UPDATE flatmate SET active = 0 WHERE id = 3;

-- [BillDao.insert]  CREATE: add a bill. The bill and ALL its shares are saved in ONE
--                   transaction: either everything is saved or nothing is.
-- START TRANSACTION;
--   INSERT INTO bill(title, category, total, paid_by, bill_date, split_type)
--          VALUES ('Groceries', 'GROCERIES', 900.00, 2, '2026-12-14', 'EQUAL');
--   INSERT INTO bill_share(bill_id, flatmate_id, weight, amount) VALUES (LAST_INSERT_ID(), 1, 1, 225.00);
--   ... one INSERT per flatmate ...
-- COMMIT;          -- (the Java code calls ROLLBACK if any statement fails)

-- [BillDao.update]  UPDATE: the "Edit bill" button. ONE transaction: change the bill row,
--                   throw away its old shares, write the new shares, then COMMIT.
-- START TRANSACTION;
--   UPDATE bill SET title = 'Monthly rent (revised)', category = 'RENT', total = 50000.00,
--          paid_by = 2, bill_date = '2026-12-02', split_type = 'EQUAL' WHERE id = 1;
--   DELETE FROM bill_share WHERE bill_id = 1;
--   INSERT INTO bill_share(bill_id, flatmate_id, weight, amount) VALUES (1, 1, 1, 16666.67);
--   ... one INSERT per flatmate ...
-- COMMIT;          -- (ROLLBACK if anything fails)

-- [BillDao.listAll]  READ: every bill with the name of the person who paid
SELECT b.id, b.title, b.category, b.total, f.name AS paid_by, b.bill_date, b.split_type
FROM bill b JOIN flatmate f ON f.id = b.paid_by
ORDER BY b.bill_date, b.id;

-- [BillDao.listAll]  READ: the shares of one bill
SELECT s.flatmate_id, f.name, s.weight, s.amount
FROM bill_share s JOIN flatmate f ON f.id = s.flatmate_id
WHERE s.bill_id = 2 ORDER BY f.id;

-- [BillDao.delete]  DELETE: delete a bill (its shares are removed by ON DELETE CASCADE)
-- DELETE FROM bill WHERE id = 5;

-- [SettlementDao.balances]  READ: "Who owes what". ONE query adds up what each person
--   paid, their share of all bills, and the payments they sent and received.
--   net = paid - owed + sent - received      (positive = gets back, negative = owes)
SELECT f.id, f.name,
  COALESCE((SELECT SUM(total)  FROM bill       WHERE paid_by     = f.id), 0) AS paid,
  COALESCE((SELECT SUM(amount) FROM bill_share WHERE flatmate_id = f.id), 0) AS owed,
  COALESCE((SELECT SUM(amount) FROM settlement WHERE from_id     = f.id), 0) AS sent,
  COALESCE((SELECT SUM(amount) FROM settlement WHERE to_id       = f.id), 0) AS received
FROM flatmate f WHERE f.active = 1 ORDER BY f.id;

-- [SettlementDao.record]  CREATE: record a payment ("Mark as paid" / "Pay now")
-- INSERT INTO settlement(from_id, to_id, amount, settled_on) VALUES (3, 1, 500.00, CURDATE());

-- [SettlementDao.list]  READ: payment history (newest first)
SELECT s.id, a.name AS from_name, b.name AS to_name, s.amount, s.settled_on
FROM settlement s JOIN flatmate a ON a.id = s.from_id JOIN flatmate b ON b.id = s.to_id
ORDER BY s.id DESC;

-- [SettlementDao.delete]  DELETE: undo a payment
-- DELETE FROM settlement WHERE id = 1;

-- [BillDao.clearAll]  DELETE: the "Reset total to 0" button (one transaction)
-- START TRANSACTION;
--   DELETE FROM settlement;
--   DELETE FROM bill;            -- bill_share rows cascade
-- COMMIT;

-- ---------------------------------------------------------------------
-- PART 4: DEMONSTRATION QUERIES (run these one by one in front of the examiner)
-- ---------------------------------------------------------------------

-- 4.1  The tables and their structure
SHOW TABLES;
DESCRIBE bill;
DESCRIBE bill_share;

-- 4.2  Who owes what for every bill (3 tables joined)
SELECT b.title AS bill, b.total, p.name AS paid_by, f.name AS flatmate, s.amount AS share
FROM bill_share s
JOIN bill b     ON b.id = s.bill_id
JOIN flatmate f ON f.id = s.flatmate_id
JOIN flatmate p ON p.id = b.paid_by
ORDER BY b.id, f.id;

-- 4.3  Total spent (the first card on the dashboard)
SELECT COUNT(*) AS bills, SUM(total) AS total_spent FROM bill;

-- 4.4  Money check: every bill's shares must add up exactly to its total.
--      An empty result means the data is correct.
SELECT b.id, b.title, b.total, SUM(s.amount) AS shares_total
FROM bill b JOIN bill_share s ON s.bill_id = b.id
GROUP BY b.id, b.title, b.total
HAVING b.total <> SUM(s.amount);

-- 4.5  Spending by category
SELECT category, COUNT(*) AS bills, SUM(total) AS spent FROM bill GROUP BY category ORDER BY spent DESC;

-- 4.6  What each person paid for (shown as "Paid for:" in the app)
SELECT f.name AS paid_by, GROUP_CONCAT(b.title ORDER BY b.id SEPARATOR ', ') AS bills, SUM(b.total) AS total
FROM bill b JOIN flatmate f ON f.id = b.paid_by GROUP BY f.id, f.name ORDER BY f.id;

-- 4.7  Rules enforced by the database itself (remove the leading -- to try them;
--      each one is rejected with an error and nothing is saved)
-- INSERT INTO bill(title, category, total, paid_by, bill_date, split_type)
--        VALUES ('Bad', 'GAS', -5, 1, CURDATE(), 'EQUAL');        -- CHECK: total must be > 0
-- INSERT INTO flatmate(name, email) VALUES ('Copy', 'aarav@flat.in');  -- UNIQUE: email already used
-- INSERT INTO bill(title, category, total, paid_by, bill_date, split_type)
--        VALUES ('Ghost', 'GAS', 10, 99, CURDATE(), 'EQUAL');      -- FOREIGN KEY: payer 99 does not exist

-- 4.8  ON DELETE CASCADE, shown safely (ROLLBACK undoes it afterwards)
START TRANSACTION;
  SELECT COUNT(*) AS shares_before FROM bill_share WHERE bill_id = 5;
  DELETE FROM bill WHERE id = 5;
  SELECT COUNT(*) AS shares_after_deleting_the_bill FROM bill_share WHERE bill_id = 5;
ROLLBACK;
SELECT COUNT(*) AS shares_restored_after_rollback FROM bill_share WHERE bill_id = 5;

-- 4.9  UPDATE, shown safely (ROLLBACK puts everything back afterwards)
START TRANSACTION;
  SELECT id, name, email FROM flatmate WHERE id = 3;
  UPDATE flatmate SET name = 'Devraj', email = 'devraj@flat.in' WHERE id = 3;
  SELECT id, name, email FROM flatmate WHERE id = 3;
  SELECT id, title, category FROM bill WHERE id = 4;
  UPDATE bill SET title = 'Water bill (corrected)', category = 'WATER' WHERE id = 4;
  SELECT id, title, category FROM bill WHERE id = 4;
ROLLBACK;
SELECT id, name, email FROM flatmate WHERE id = 3;
