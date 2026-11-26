# 🍽️ Restaurant Ordering and Kitchen Management System

A restaurant management application built with **Java** and **SQLite (JDBC)**. It manages food categories, customer orders, billing and kitchen preparation, with multiple orders processed **concurrently** by chef threads and live order status updates.

## ✨ Features

- **Menu management**: add, view and delete food categories and menu items with price and preparation time
- **Order placement**: take orders for any table with multiple items and quantities
- **Concurrent kitchen processing**: each chef runs as a separate thread and prepares one order at a time, in parallel with the other chefs
- **Order status tracking**: `PLACED → PREPARING → READY → SERVED → PAID` (queued orders can be `CANCELLED`)
- **Billing**: itemized bills with 8% tax; only served orders can be paid
- **Persistent storage**: all data is stored in a SQLite database

## 🛠️ Tech Stack

| Layer | Technology |
|-------|-----------|
| Language | Java (JDK 14+) |
| Database | SQLite |
| Connectivity | JDBC (sqlite-jdbc driver) |
| Concurrency | Java Threads |
| Frontend | HTML, CSS, JavaScript |

## 🗄️ Database Tables

- `categories`: food categories
- `menu_items`: items with price and prep time
- `orders`: customer orders and their status
- `order_items`: items in each order
- `bills`: billing records with tax and total

## ⚙️ How Concurrency Works

Each chef is a thread that claims the oldest `PLACED` order using a single atomic SQL statement:

```sql
UPDATE orders SET status = 'PREPARING' WHERE id = ? AND status = 'PLACED'
```

Because the claim only succeeds while the status is still `PLACED`, two chefs can never take the same order.

## 🚀 How to Run

### Requirements
- JDK 14 or newer
- `sqlite-jdbc` jar (included in this repo)

### Run on Windows
Double-click `start.bat`, or run these commands in the project folder:

```bash
javac -cp sqlite-jdbc-3.54.1.0.jar *.java
java -cp ".;sqlite-jdbc-3.54.1.0.jar" Main 3 4
```

On Linux or macOS, use `:` instead of `;` in the classpath.

The two optional arguments are the **number of chefs** and a **speed multiplier** for the kitchen clock.

## 📁 Project Structure

```
├── Main.java               # Entry point
├── Database.java           # JDBC connection and schema setup
├── RestaurantService.java  # Menu, order, status and billing logic (SQL)
├── Kitchen.java            # Chef threads for concurrent order processing
├── WebServer.java          # Web server for the browser interface
├── schema.sql              # Database tables
├── menu_seed.sql           # Sample menu data
├── index.html              # Web interface
└── start.bat               # Windows launcher
```

## 👨‍💻 Author

**Mithesh Kumar P**, 2nd Year Student, Thiagarajar College of Engineering
