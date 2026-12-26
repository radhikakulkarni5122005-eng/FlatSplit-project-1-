# FlatSplit: Utility Bill Splitter for Flatmates

A web application that helps flatmates share rent and utility bills fairly.
Users add flatmates and bills, the app splits each bill equally or by weight, shows who owes whom,
suggests the fewest payments to settle up, and stores everything in a **MySQL** database.

**Backend:** Java 21 + JDBC  |  **Database:** MySQL 8  |  **Frontend:** HTML, CSS, JavaScript

## Features
- Add, edit and remove flatmates
- Add, edit and delete bills (equal split or split by weight, exact to the paisa)
- Rupee amounts typed the Indian way, e.g. `2,50,190`
- "Who owes what" with the bills each person paid for
- Settle-up plan with the fewest payments, and a search bar to check who has paid back (with a Pay now button)
- Payment history with undo, and a reset button
- Dark mode and phone layout

## CRUD operations
| Operation | In the app | Java (JDBC) | SQL |
|---|---|---|---|
| Create | Add flatmate, add bill, Mark as paid | `FlatmateDao.add`, `BillDao.insert`, `SettlementDao.record` | `INSERT` |
| Read | Dashboard, balances, bills, search | `FlatmateDao.listActive`, `BillDao.listAll`, `SettlementDao.balances` | `SELECT` |
| Update | Edit flatmate, Edit bill | `FlatmateDao.update`, `BillDao.update` | `UPDATE` (+ rebuild shares in one transaction) |
| Delete | Delete bill, Undo payment, Reset | `BillDao.delete`, `SettlementDao.delete`, `BillDao.clearAll` | `DELETE` |

## Where to look
| Folder / file | What it contains |
|---|---|
| `database/flatsplit_database.sql` | All SQL: 4 tables, sample data, every query the app runs, demo queries |
| `resources/schema.sql` | The CREATE TABLE statements the app runs at start-up |
| `src/com/billsplitter/dao/` | Java + JDBC code that runs the SQL |
| `src/com/billsplitter/service/` | Bill splitting maths and the settle-up algorithm |
| `src/com/billsplitter/web/` | The REST API (JDK HttpServer) |
| `frontend/` | `index.html`, `style.css`, `app.js` |
| `test/SelfTest.java` | Automatic tests |

## Run it
Needs **JDK 21+** and **MySQL 8** running locally (user `root`; set `DB_PASS` if your password is not `root`).

Windows: `set DB_PASS=yourpassword` then `run.bat`  |  Mac/Linux: `export DB_PASS=yourpassword` then `./run.sh`

The browser opens at http://localhost:8080. The database and tables are created automatically.
In VS Code you can also use the Run and Debug button (`.vscode/launch.json`).

## Author
USN: 2JR24CS072
