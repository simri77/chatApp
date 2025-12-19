# Chat App

A simple multi-client TCP chat server with Java Swing GUI client and MySQL logging.

## Features
- TCP-based chat server supporting multiple clients.
- Console and GUI clients.
- Message logging to MySQL database.
- Telegram-like GUI with message bubbles.

## Setup
1. Set up MySQL database using `schema.sql`.
2. Run `Server.java` with system properties for DB connection:
   ```
   java -Ddb.url=jdbc:mysql://localhost:3306/chatapp -Ddb.user=root -Ddb.pass=yourpassword Server
   ```
3. Run `Client.java` or `ChatGUI.java` to connect.

## Privacy and Security Notes
- Database credentials are passed via system properties, not hardcoded in the code.
- No personal data is stored; only chat messages with timestamps.
- Ensure your MySQL server is secure (use strong passwords, limit access).
- Do not commit real credentials to the repo.
- The app runs locally; no internet exposure unless you host the server publicly.

## License
MIT License

## Setup
1. Set up MySQL database using schema.sql.
2. Run Server.java with system properties for DB connection (e.g., -Ddb.url=jdbc:mysql://localhost:3306/chatapp -Ddb.user=root -Ddb.pass=password).
3. Run Client.java or ChatGUI.java to connect.

## Privacy and Security Notes
- Database credentials are passed via system properties, not hardcoded.
- No personal data is stored; only chat messages.
- Ensure your MySQL server is secure and not exposed publicly.

## License
MIT License
