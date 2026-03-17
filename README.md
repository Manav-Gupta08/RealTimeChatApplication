#  RealTime Chat — Java Socket Chat Application

A production-quality, real-time multi-user chat application built using **Java Socket Programming**, **multithreading**, and a **JavaFX GUI client**.

This project demonstrates clean OOP design, thread-safe architecture, and scalable server-side patterns — making it a strong **resume-ready backend + systems project**.

---

##  Features

###  Core

* Multi-user real-time messaging over TCP sockets
* Username registration with validation
* Timestamped message broadcasting within rooms
* Live online user list (auto-updated)

###  Advanced

* **Private Messaging** → `/pm <user> <message>`
* **Multiple Chat Rooms** → `/join <room>`
* **Join/Leave Notifications**
* **Graceful Disconnect** → `/quit` or window close
* **JavaFX GUI Client** with:

    * Dark-themed UI
    * Colour-coded messages
    * Clickable users & rooms
    * Quick command buttons

---

##  Project Structure

```
RealTimeChatApplication/
└── src/
    └── main/
        └── java/
            └── org/example/
                ├── server/
                │   ├── ChatServer.java
                │   └── ClientHandler.java
                ├── client/
                │   ├── ChatClient.java
                │   └── ChatClientGUI.java
                ├── model/
                │   └── Message.java
                ├── util/
                │   └── ServerUtils.java
                └── Main.java
```

---

##  Architecture

```
ChatServer (TCP)
│
├── ExecutorService (Thread Pool)
├── ConcurrentHashMap → Active Clients
├── ConcurrentHashMap → Rooms
│
└── ClientHandler (per client thread)
     ├── Reads input
     ├── Parses commands
     └── Sends responses
     
Clients:
├── ChatClient (Terminal)
└── ChatClientGUI (JavaFX)
```

---

##  Tech Stack

* **Java (JDK 17+)**
* **JavaFX (21.0.2)**
* **Maven**
* **Sockets (TCP)**
* **Multithreading (ExecutorService)**

---

##  Running the Application

###  1. Start the Server

```bash
mvn compile
java -cp target/classes org.example.Main
```

Expected output:

```
Server started on port 12345
Waiting for client connections...
```

---

###  2. Run GUI Client

```bash
mvn javafx:run
```

---

###  3. Test with Multiple Users

* Run `mvn javafx:run` multiple times
* Use different usernames
* Start chatting 🎉

---

##  Chat Commands

| Command            | Description         |
| ------------------ | ------------------- |
| `message`          | Send public message |
| `/pm <user> <msg>` | Private message     |
| `/join <room>`     | Join/create room    |
| `/rooms`           | List rooms          |
| `/users`           | List users          |
| `/help`            | Show commands       |
| `/quit`            | Disconnect          |

---

##  GUI Overview

* 🟢 Public messages
* 🟣 Private messages
* 🟡 System messages

### Features:

* Click user → auto `/pm`
* Click room → auto `/join`
* Enter key → send message

---

##  Multi-User Support

### Same Device:

Run multiple GUI instances

### LAN (Same WiFi):

* Find your IP:

  ```bash
  ifconfig | grep inet
  ```
* Friend connects using:

  ```
  Host: <your-ip>
  Port: 12345
  ```

---

##  Key Design Decisions

| Concept         | Implementation         | Benefit                |
| --------------- | ---------------------- | ---------------------- |
| Thread Pool     | `ExecutorService`      | Controlled concurrency |
| Thread Safety   | `ConcurrentHashMap`    | Safe shared state      |
| Client Handling | One thread per client  | Scalable               |
| GUI Updates     | `Platform.runLater`    | Thread-safe UI         |
| Clean Shutdown  | `/quit` + window close | Resource safety        |

---

##  Current Limitations

*  No database (messages not persisted)
*  No authentication system
*  No message history

---

##  Future Improvements

* ✅ MySQL / PostgreSQL integration (message persistence)
* ✅ User authentication (login system)
* ✅ WebSocket upgrade (Spring Boot)
* ✅ File sharing
* ✅ Deployment on cloud

---

##  Author

**Manav Gupta**

Computer Science Student | Backend Developer

GitHub: https://github.com/Manav-Gupta08

---

## 📄 License

This project is for educational and portfolio purposes.
