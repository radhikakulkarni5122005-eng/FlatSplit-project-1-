CREATE TABLE IF NOT EXISTS flatmate (
  id      INT AUTO_INCREMENT PRIMARY KEY,
  name    VARCHAR(60)  NOT NULL,
  email   VARCHAR(120) NOT NULL UNIQUE,
  active  TINYINT(1)   NOT NULL DEFAULT 1
);

CREATE TABLE IF NOT EXISTS bill (
  id          INT AUTO_INCREMENT PRIMARY KEY,
  title       VARCHAR(100) NOT NULL,
  category    ENUM('RENT','ELECTRICITY','WATER','GAS','INTERNET','GROCERIES','OTHER') NOT NULL,
  total       DECIMAL(10,2) NOT NULL CHECK (total > 0),
  paid_by     INT NOT NULL,
  bill_date   DATE NOT NULL,
  split_type  ENUM('EQUAL','WEIGHTED') NOT NULL,
  CONSTRAINT fk_bill_payer FOREIGN KEY (paid_by) REFERENCES flatmate(id)
);

CREATE TABLE IF NOT EXISTS bill_share (
  id           INT AUTO_INCREMENT PRIMARY KEY,
  bill_id      INT NOT NULL,
  flatmate_id  INT NOT NULL,
  weight       DECIMAL(6,2)  NOT NULL,
  amount       DECIMAL(10,2) NOT NULL,
  UNIQUE KEY uq_bill_person (bill_id, flatmate_id),
  CONSTRAINT fk_share_bill FOREIGN KEY (bill_id)     REFERENCES bill(id) ON DELETE CASCADE,
  CONSTRAINT fk_share_flatmate FOREIGN KEY (flatmate_id) REFERENCES flatmate(id)
);

CREATE TABLE IF NOT EXISTS settlement (
  id          INT AUTO_INCREMENT PRIMARY KEY,
  from_id     INT NOT NULL,
  to_id       INT NOT NULL,
  amount      DECIMAL(10,2) NOT NULL CHECK (amount > 0),
  settled_on  DATE NOT NULL,
  CONSTRAINT fk_set_from FOREIGN KEY (from_id) REFERENCES flatmate(id),
  CONSTRAINT fk_set_to   FOREIGN KEY (to_id)   REFERENCES flatmate(id)
);
