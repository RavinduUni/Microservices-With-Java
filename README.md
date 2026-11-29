# 🧠 Quiz Microservice Application

A **Quiz Application** built with **Spring Boot 4** and **Spring Cloud 2026**, split into small, independent **microservices**.
It lets you manage a bank of questions, generate random quizzes from a category, serve those quizzes to users (without revealing the answers), and calculate scores.

This project shows the core building blocks of a microservice system:

| Building block | Technology | Module |
|---|---|---|
| Service Registry (Service Discovery) | Netflix **Eureka Server** | `service-registry` |
| API Gateway (single entry point) | **Spring Cloud Gateway** (Server WebMVC) | `api-gateway` |
| Business service #1 | Spring Boot + JPA + MySQL | `question-service` |
| Business service #2 | Spring Boot + JPA + MySQL + **OpenFeign** | `quiz-service` |
| Client-side load balancing | **Spring Cloud LoadBalancer** (via Feign) | used inside `quiz-service` |

---

## 📑 Table of Contents

1. [What is a Microservice Architecture?](#-what-is-a-microservice-architecture)
2. [Architecture Diagram](#-architecture-diagram)
3. [Project Structure](#-project-structure)
4. [The Components Explained](#-the-components-explained)
5. [How Everything Is Connected](#-how-everything-is-connected)
6. [Request Flows (Step by Step)](#-request-flows-step-by-step)
7. [API Reference](#-api-reference)
8. [Database Design](#-database-design)
9. [Tech Stack](#-tech-stack)
10. [Getting Started](#-getting-started)
11. [Testing the Application](#-testing-the-application)
12. [Load Balancing Demo](#-load-balancing-demo-multiple-instances)
13. [Notes & Possible Improvements](#-notes--possible-improvements)

---

## 🏗 What is a Microservice Architecture?

In a traditional **monolithic** application, all features (questions, quizzes, scoring…) live in **one big application** with **one database**. If one part breaks or needs to scale, the whole app is affected.

In a **microservice** architecture, the application is split into **small, independent services**, each:

- doing **one job** (Single Responsibility),
- running as its **own process** on its **own port**,
- owning its **own database**,
- talking to other services over **HTTP/REST**.

In this project, the original "quiz app" monolith is split into:

- **Question Service** → owns everything about *questions* (the question bank, correct answers, scoring).
- **Quiz Service** → owns everything about *quizzes* (a quiz title + which question IDs belong to it).

Because services are separate, they need some extra infrastructure to work together:

- 🗺 A **Service Registry** – a "phone book" so services can find each other without hard-coded URLs.
- 🚪 An **API Gateway** – a single "front door" so clients don't need to know about every service.

---

## 🖼 Architecture Diagram

### High-level overview

```mermaid
flowchart TB
    client["👤 Client<br/>(Postman / Browser / Frontend)"]

    subgraph infra["Infrastructure Layer"]
        gateway["🚪 API Gateway<br/>api-gateway<br/>port 8765"]
        registry["🗺 Service Registry<br/>Eureka Server<br/>port 8761"]
    end

    subgraph services["Business Services Layer"]
        quiz["📝 Quiz Service<br/>quiz-service<br/>port 8082"]
        question["❓ Question Service<br/>question-service<br/>port 8080 (default)"]
    end

    subgraph data["Data Layer (MySQL :3306)"]
        quizdb[("🗄 quiz_service DB<br/>quiz, quiz_question_ids")]
        questiondb[("🗄 quizapp DB<br/>question")]
    end

    client -- "1. HTTP request" --> gateway
    gateway -- "2. Where is QUIZ-SERVICE / QUESTION-SERVICE?" --> registry
    gateway -- "3. Forward request" --> quiz
    gateway -- "3. Forward request" --> question

    quiz -- "Feign client call<br/>(load-balanced)" --> question
    quiz -. "looks up QUESTION-SERVICE" .-> registry

    quiz -. "register + heartbeat" .-> registry
    question -. "register + heartbeat" .-> registry
    gateway -. "register + fetch registry" .-> registry

    quiz --> quizdb
    question --> questiondb
```

**Legend**

- **Solid arrows** → real request traffic (HTTP calls).
- **Dotted arrows** → service-discovery traffic (registration, heartbeats, look-ups).

### Startup / registration sequence

```mermaid
sequenceDiagram
    autonumber
    participant R as 🗺 Eureka Server (8761)
    participant Q as ❓ Question Service (8080)
    participant Z as 📝 Quiz Service (8082)
    participant G as 🚪 API Gateway (8765)

    Note over R: Started first. Waits for clients.
    Q->>R: Register "QUESTION-SERVICE" @ host:8080
    Z->>R: Register "QUIZ-SERVICE" @ host:8082
    G->>R: Register "API-GATEWAY" @ host:8765
    loop every 30 seconds
        Q->>R: Heartbeat (I'm alive)
        Z->>R: Heartbeat (I'm alive)
        G->>R: Heartbeat (I'm alive)
    end
    Z->>R: Fetch registry (cache list of services)
    G->>R: Fetch registry (cache list of services)
```

---

## 📂 Project Structure

The repository contains **4 independent Spring Boot (Maven) projects**. Each one is built and run separately.

```text
quiz-microservice/
│
├── service-registry/                 # 🗺 Eureka Server (port 8761)
│   ├── pom.xml
│   └── src/main/
│       ├── java/com/example/Main.java            # @EnableEurekaServer
│       └── resources/application.yml
│
├── api-gateway/                      # 🚪 Spring Cloud Gateway (port 8765)
│   ├── pom.xml
│   └── src/main/
│       ├── java/com/example/Main.java
│       └── resources/application.yml             # explicit lb:// routes
│
├── question-service/                 # ❓ Question bank + scoring (port 8080)
│   ├── pom.xml
│   └── src/main/
│       ├── java/com/example/
│       │   ├── Main.java
│       │   ├── controller/QuestionController.java   # REST endpoints /question/**
│       │   ├── service/QuestionService.java         # business logic
│       │   ├── Repository/QuestionRepository.java   # JPA + native random query
│       │   ├── entity/Question.java                 # DB table "question"
│       │   └── model/
│       │       ├── QuestionWrapper.java             # question WITHOUT the answer
│       │       └── AnswerResponse.java              # {id, answer} from user
│       └── resources/application.yml
│
└── quiz-service/                     # 📝 Quiz management (port 8082)
    ├── pom.xml
    └── src/main/
        ├── java/com/example/
        │   ├── Main.java                            # @EnableFeignClients
        │   ├── controller/QuizController.java       # REST endpoints /quiz/**
        │   ├── service/QuizService.java             # business logic
        │   ├── feign/QuizInterface.java             # Feign client -> QUESTION-SERVICE
        │   ├── repository/QuizRepository.java
        │   ├── entity/Quiz.java                     # DB table "quiz"
        │   └── model/
        │       ├── QuizDto.java                     # create-quiz request body
        │       ├── QuestionWrapper.java
        │       └── AnswerResponse.java
        └── resources/application.yml
```

Every business service follows the classic **layered architecture**:

```mermaid
flowchart LR
    C["Controller<br/>(REST API)"] --> S["Service<br/>(Business logic)"] --> R["Repository<br/>(Spring Data JPA)"] --> D[("MySQL")]
    S -. "quiz-service only" .-> F["Feign Client<br/>(calls other service)"]
```

---

## 🧩 The Components Explained

### 1. 🗺 Service Registry – `service-registry` (Eureka Server, port **8761**)

**What it is:** A **phone book** for microservices.

**Why we need it:** Services can run on any host/port, and there may be several copies (instances) of the same service. Hard-coding URLs like `http://localhost:8080` doesn't scale. Instead, every service **registers its name and address** with Eureka, and anyone who needs it **asks Eureka by name**.

**How it is configured:**

```java
@SpringBootApplication
@EnableEurekaServer          // turns this Spring Boot app into a Eureka Server
public class Main { ... }
```

```yaml
server:
  port: 8761
eureka:
  instance:
    hostname: localhost
  client:
    register-with-eureka: false   # the registry does not register itself
    fetch-registry: false         # ...and does not need to download the registry
```

**How it works:**

1. When a service starts, it sends a **register** request: *"I am `QUESTION-SERVICE`, reachable at `192.168.x.x:8080`."*
2. Every ~30 seconds, each service sends a **heartbeat**: *"I'm still alive."*
3. If heartbeats stop (service crashed), Eureka **removes** that instance after a timeout.
4. Clients (gateway, quiz-service) **download and cache** the registry, so look-ups are fast.

👉 Dashboard: open **http://localhost:8761** to see all registered services.

> Service names are shown in **UPPERCASE** in Eureka (`QUIZ-SERVICE`, `QUESTION-SERVICE`, `API-GATEWAY`). They come from `spring.application.name` in each service's `application.yml`.

---

### 2. 🚪 API Gateway – `api-gateway` (port **8765**)

**What it is:** The **single front door** of the whole system.

**Why we need it:** Without a gateway, a client would have to know that quizzes live on port 8082 and questions on port 8080 (and what happens when there are 3 copies of each?). The gateway hides all of that: the client only talks to **`localhost:8765`**.

**How it is configured:**

Dependencies: `spring-cloud-starter-gateway-server-webmvc` + `spring-cloud-starter-netflix-eureka-client`.

This project uses the **WebMVC (servlet)** flavour of Spring Cloud Gateway. Its routes are defined **explicitly** under `spring.cloud.gateway.server.webmvc.routes`:

```yaml
spring:
  application:
    name: api-gateway
  cloud:
    gateway:
      server:
        webmvc:
          routes:
            # Clean routes:  /quiz/**  and  /question/**
            - id: quiz-service
              uri: lb://quiz-service          # lb:// = look up in Eureka + load-balance
              predicates:
                - Path=/quiz/**
            - id: question-service
              uri: lb://question-service
              predicates:
                - Path=/question/**

            # Service-ID prefixed routes:  /QUIZ-SERVICE/**  and  /QUESTION-SERVICE/**
            - id: quiz-service-by-id
              uri: lb://quiz-service
              predicates:
                - Path=/QUIZ-SERVICE/**,/quiz-service/**
              filters:
                - StripPrefix=1               # remove "/QUIZ-SERVICE" before forwarding
            - id: question-service-by-id
              uri: lb://question-service
              predicates:
                - Path=/QUESTION-SERVICE/**,/question-service/**
              filters:
                - StripPrefix=1
server:
  port: 8765
```

**Key ideas:**

| Part | Meaning |
|---|---|
| `id` | Just a unique name for the route |
| `predicates: Path=...` | *Which* incoming requests this route handles |
| `uri: lb://quiz-service` | *Where* to send them. `lb://` tells the gateway to ask **Eureka** for the instances of `quiz-service` and **load-balance** between them, so no host or port is hard-coded |
| `filters: StripPrefix=1` | Removes the first path segment (`/QUIZ-SERVICE`) before forwarding |

**Two equivalent URL styles are supported:**

```
Clean style:        http://localhost:8765/quiz/get/1
                                          └───┬────┘
                                 matched by Path=/quiz/** → forwarded as /quiz/get/1

Service-ID style:   http://localhost:8765/QUIZ-SERVICE/quiz/get/1
                                          └────┬─────┘└────┬────┘
                                       stripped (StripPrefix=1)   forwarded as /quiz/get/1
```

Steps for each request:

1. Client calls `http://localhost:8765/quiz/get/1` (or `/QUIZ-SERVICE/quiz/get/1`).
2. The gateway finds the route whose `Path` predicate matches, and its `uri` is `lb://quiz-service`.
3. The load balancer asks the (cached) Eureka registry: *"QUIZ-SERVICE is at `host:8082`"*.
4. If several instances exist, it picks one (round-robin).
5. Filters run (e.g. `StripPrefix`), then the gateway forwards `GET /quiz/get/1` to that instance.
6. The response travels back through the gateway to the client.

> If a service isn't running or registered yet, the gateway answers **503 "Unable to find instance for quiz-service"**. A path that matches no route returns **404**.

---

### 3. ❓ Question Service – `question-service` (port **8080**, Spring Boot default)

**Responsibility:** Owns the **question bank** and is the only service that knows the **correct answers**.

- CRUD operations for questions (add, update, delete, list, filter by category).
- Picks **random question IDs** for a new quiz:
  ```sql
  SELECT q.id FROM question q WHERE q.category = :category ORDER BY RAND() LIMIT :numQ
  ```
- Converts questions to **`QuestionWrapper`** objects (all fields **except `rightAnswer`**) so users never see answers.
- **Calculates the score** by comparing the user's answers with the stored `rightAnswer`.

**Database:** MySQL schema `quizapp`, table `question`.

**Registers in Eureka as:** `QUESTION-SERVICE`.

---

### 4. 📝 Quiz Service – `quiz-service` (port **8082**)

**Responsibility:** Owns **quizzes**. A quiz is just a **title + a list of question IDs**. It does **not** store question text or answers – that data belongs to the Question Service.

Whenever it needs question data, it **calls the Question Service** using a **Feign client**:

```java
@FeignClient("QUESTION-SERVICE")          // <- the NAME in Eureka, not a URL!
public interface QuizInterface {

    @GetMapping("question/generate")
    ResponseEntity<List<Integer>> getQuestionsForQuiz(@RequestParam String category,
                                                      @RequestParam Integer numQ);

    @PostMapping("question/getQuestions")
    ResponseEntity<List<QuestionWrapper>> getQuestionsFromId(@RequestBody List<Integer> questionIds);

    @PostMapping("question/getScore")
    ResponseEntity<Integer> getScore(@RequestBody List<AnswerResponse> responses);
}
```

`@EnableFeignClients` on the `Main` class activates this.

**Database:** MySQL schema `quiz_service`, tables `quiz` and `quiz_question_ids`.

**Registers in Eureka as:** `QUIZ-SERVICE`.

---

## 🔗 How Everything Is Connected

### How do services find the Service Registry?

Every service that has the dependency `spring-cloud-starter-netflix-eureka-client` (gateway, quiz-service, question-service) **automatically** becomes a Eureka client. By default, a Eureka client connects to:

```
http://localhost:8761/eureka/
```

That is exactly where our `service-registry` runs, so **no extra configuration is needed**. (If the registry ran elsewhere, you'd set `eureka.client.service-url.defaultZone`.)

### How does the Quiz Service call the Question Service? (Feign + Eureka + LoadBalancer)

This is the key **service-to-service** communication in the project:

```mermaid
sequenceDiagram
    autonumber
    participant QS as 📝 QuizService (code)
    participant F as Feign Client<br/>(QuizInterface)
    participant LB as Spring Cloud<br/>LoadBalancer
    participant R as 🗺 Eureka Registry<br/>(local cache)
    participant Q as ❓ Question Service

    QS->>F: quizInterface.getQuestionsForQuiz("Java", 5)
    F->>LB: Need an instance of "QUESTION-SERVICE"
    LB->>R: List instances of QUESTION-SERVICE
    R-->>LB: [host:8080, host:8081, ...]
    LB-->>F: Pick one (round-robin) → host:8080
    F->>Q: GET http://host:8080/question/generate?category=Java&numQ=5
    Q-->>F: [3, 7, 12, 1, 9]
    F-->>QS: ResponseEntity<List<Integer>>
```

1. The developer just calls a **Java method** – Feign generates the HTTP code.
2. `"QUESTION-SERVICE"` is a **logical name**, resolved through **Eureka**.
3. The **LoadBalancer** spreads calls across all running instances.

### Connection summary

| From | To | How | Purpose |
|---|---|---|---|
| question-service | service-registry | Eureka client (register + heartbeat) | Be discoverable |
| quiz-service | service-registry | Eureka client (register + heartbeat + fetch) | Be discoverable & discover others |
| api-gateway | service-registry | Eureka client (register + fetch) | Know where to route requests |
| Client | api-gateway | HTTP (port 8765) | Single entry point |
| api-gateway | quiz-service / question-service | HTTP, routed by service ID | Forward client requests |
| quiz-service | question-service | **OpenFeign** + LoadBalancer | Get question IDs, questions, score |
| question-service | MySQL `quizapp` | JPA / Hibernate | Store questions |
| quiz-service | MySQL `quiz_service` | JPA / Hibernate | Store quizzes |

---

## 🔄 Request Flows (Step by Step)

### Flow 1 – Create a quiz

```mermaid
sequenceDiagram
    autonumber
    actor U as 👤 Client
    participant G as 🚪 API Gateway
    participant Z as 📝 Quiz Service
    participant Q as ❓ Question Service
    participant ZDB as 🗄 quiz_service DB
    participant QDB as 🗄 quizapp DB

    U->>G: POST /QUIZ-SERVICE/quiz/create<br/>{"category":"Java","numQuestions":5,"title":"Java Quiz"}
    G->>Z: POST /quiz/create
    Z->>Q: (Feign) GET /question/generate?category=Java&numQ=5
    Q->>QDB: SELECT id ... ORDER BY RAND() LIMIT 5
    QDB-->>Q: [3, 7, 12, 1, 9]
    Q-->>Z: [3, 7, 12, 1, 9]
    Z->>ZDB: INSERT quiz(title) + quiz_question_ids
    Z-->>G: 201 "Success"
    G-->>U: 201 "Success"
```

### Flow 2 – Get quiz questions (answers hidden)

```mermaid
sequenceDiagram
    autonumber
    actor U as 👤 Client
    participant G as 🚪 API Gateway
    participant Z as 📝 Quiz Service
    participant Q as ❓ Question Service

    U->>G: GET /QUIZ-SERVICE/quiz/get/1
    G->>Z: GET /quiz/get/1
    Z->>Z: Load quiz #1 → questionIds [3,7,12,1,9]
    Z->>Q: (Feign) POST /question/getQuestions  [3,7,12,1,9]
    Q->>Q: Load questions → map to QuestionWrapper (no rightAnswer)
    Q-->>Z: List<QuestionWrapper>
    Z-->>G: 200 List<QuestionWrapper>
    G-->>U: 200 questions + options (no answers)
```

### Flow 3 – Submit answers & get score

```mermaid
sequenceDiagram
    autonumber
    actor U as 👤 Client
    participant G as 🚪 API Gateway
    participant Z as 📝 Quiz Service
    participant Q as ❓ Question Service

    U->>G: POST /QUIZ-SERVICE/quiz/submit<br/>[{"id":3,"answer":"JVM"}, ...]
    G->>Z: POST /quiz/submit
    Z->>Q: (Feign) POST /question/getScore
    Q->>Q: Compare each answer with rightAnswer
    Q-->>Z: 4
    Z-->>G: 200 4
    G-->>U: 200 4  (correct answers count)
```

> 💡 Notice the **separation of concerns**: the Quiz Service never sees correct answers. Only the Question Service, which owns that data, does the scoring.

---

## 📘 API Reference

> Base URL through the gateway: **`http://localhost:8765`**
> You can also call a service directly on its own port (useful for debugging).

### Quiz Service (`/QUIZ-SERVICE/...` via gateway, or `http://localhost:8082`)

| Method | Endpoint | Body | Response | Description |
|---|---|---|---|---|
| `POST` | `/quiz/create` | `QuizDto` | `201` `"Success"` | Create a quiz with random questions from a category |
| `GET` | `/quiz/get/{id}` | – | `200` `List<QuestionWrapper>` | Get a quiz's questions (no answers) |
| `POST` | `/quiz/submit` | `List<AnswerResponse>` | `200` `Integer` | Submit answers, returns number of correct answers |

### Question Service (`/QUESTION-SERVICE/...` via gateway, or `http://localhost:8080`)

| Method | Endpoint | Body / Params | Response | Description |
|---|---|---|---|---|
| `GET` | `/question/allQuestions` | – | `List<Question>` | All questions |
| `GET` | `/question/category/{category}` | – | `List<Question>` | Questions in a category |
| `POST` | `/question/add` | `Question` | `201` text | Add a question |
| `PUT` | `/question/update` | `Question` (with `id`) | `Question` | Update a question |
| `DELETE` | `/question/delete/{id}` | – | text | Delete a question |
| `GET` | `/question/generate` | `?category=&numQ=` | `List<Integer>` | Random question IDs *(used by quiz-service)* |
| `POST` | `/question/getQuestions` | `List<Integer>` | `List<QuestionWrapper>` | Questions by IDs without answers *(used by quiz-service)* |
| `POST` | `/question/getScore` | `List<AnswerResponse>` | `Integer` | Calculate score *(used by quiz-service)* |

### Data models (JSON)

```jsonc
// Question (question-service entity)
{
  "id": 1,
  "questionTitle": "What does JVM stand for?",
  "option1": "Java Virtual Machine",
  "option2": "Java Variable Method",
  "option3": "Just Virtual Memory",
  "option4": "Java Visual Model",
  "rightAnswer": "Java Virtual Machine",
  "difficultyLevel": "Easy",
  "category": "Java"
}

// QuestionWrapper (what users see – NO rightAnswer, NO category)
{ "id": 1, "questionTitle": "...", "option1": "...", "option2": "...",
  "option3": "...", "option4": "...", "difficultyLevel": "Easy" }

// QuizDto (create quiz request)
{ "category": "Java", "numQuestions": 5, "title": "Java Basics Quiz" }

// AnswerResponse (submit answers)
{ "id": 1, "answer": "Java Virtual Machine" }
```

---

## 🗄 Database Design

Following the **Database-per-Service** pattern, each service has its **own schema**. Tables are created automatically by Hibernate (`ddl-auto: update`).

```mermaid
erDiagram
    QUESTION {
        int id PK
        string question_title
        string option1
        string option2
        string option3
        string option4
        string right_answer
        string difficulty_level
        string category
    }

    QUIZ {
        int id PK
        string title
    }

    QUIZ_QUESTION_IDS {
        int quiz_id FK
        int question_ids "logical reference to QUESTION.id"
    }

    QUIZ ||--o{ QUIZ_QUESTION_IDS : "has"
    QUIZ_QUESTION_IDS }o..|| QUESTION : "refers to (via REST, not FK)"
```

| Service | Schema | Tables |
|---|---|---|
| question-service | `quizapp` | `question` |
| quiz-service | `quiz_service` | `quiz`, `quiz_question_ids` (from `@ElementCollection`) |

> ⚠️ There is **no foreign key** between `quiz_question_ids.question_ids` and `question.id` – they live in different databases. The link is maintained **through REST calls**, which is normal in microservices.

---

## 🛠 Tech Stack

| Category | Technology |
|---|---|
| Language | Java 21 |
| Framework | Spring Boot 4.2.0 |
| Cloud | Spring Cloud 2026.0.0 |
| Service Discovery | Spring Cloud Netflix Eureka (Server & Client) |
| API Gateway | Spring Cloud Gateway – Server WebMVC |
| Inter-service calls | Spring Cloud OpenFeign + Spring Cloud LoadBalancer |
| Persistence | Spring Data JPA / Hibernate |
| Database | MySQL 8 |
| Boilerplate reduction | Lombok |
| Build tool | Maven |

---

## 🚀 Getting Started

### Prerequisites

- **Java 21** (JDK)
- **Maven 3.9+** (or use your IDE's built-in Maven)
- **MySQL 8** running on `localhost:3306`

### 1. Create the databases

```sql
CREATE DATABASE quizapp;        -- used by question-service
CREATE DATABASE quiz_service;   -- used by quiz-service
```

The default credentials in both services' `application.yml` are `root` / `123`. Change them to match your MySQL setup.

### 2. Start the services **in this order**

| Order | Service | Command (inside the module folder) | URL |
|---|---|---|---|
| 1️⃣ | service-registry | `mvn spring-boot:run` | http://localhost:8761 |
| 2️⃣ | question-service | `mvn spring-boot:run` | http://localhost:8080 |
| 3️⃣ | quiz-service | `mvn spring-boot:run` | http://localhost:8082 |
| 4️⃣ | api-gateway | `mvn spring-boot:run` | http://localhost:8765 |

> **Why this order?** The registry must be up first so others can register. Business services and the gateway can start in any order afterwards, but it can take up to ~30 seconds for a new service to appear in other services' cached registries.

Or run each module's `Main` class from IntelliJ IDEA.

### 3. Verify

Open **http://localhost:8761** – you should see `API-GATEWAY`, `QUESTION-SERVICE` and `QUIZ-SERVICE` listed under *Instances currently registered with Eureka*.

---

## 🧪 Testing the Application

Using `curl` (or import the same requests in Postman):

```bash
# 1) Add some questions
curl -X POST http://localhost:8765/QUESTION-SERVICE/question/add \
  -H "Content-Type: application/json" \
  -d '{"questionTitle":"What does JVM stand for?","option1":"Java Virtual Machine","option2":"Java Variable Method","option3":"Just Virtual Memory","option4":"Java Visual Model","rightAnswer":"Java Virtual Machine","difficultyLevel":"Easy","category":"Java"}'

# 2) List all questions
curl http://localhost:8765/QUESTION-SERVICE/question/allQuestions

# 3) Create a quiz with 1 random Java question
curl -X POST http://localhost:8765/QUIZ-SERVICE/quiz/create \
  -H "Content-Type: application/json" \
  -d '{"category":"Java","numQuestions":1,"title":"Java Basics"}'

# 4) Get quiz #1 (answers hidden)
curl http://localhost:8765/QUIZ-SERVICE/quiz/get/1

# 5) Submit answers
curl -X POST http://localhost:8765/QUIZ-SERVICE/quiz/submit \
  -H "Content-Type: application/json" \
  -d '[{"id":1,"answer":"Java Virtual Machine"}]'
# -> 1
```

---

## ⚖ Load Balancing Demo (Multiple Instances)

Because services are found **by name** and not by URL, you can run **several instances** of the Question Service and the traffic is shared automatically.

```bash
# Instance 1 (default port 8080)
cd question-service
mvn spring-boot:run

# Instance 2 on another port
mvn spring-boot:run -Dspring-boot.run.arguments=--server.port=8081
```

```mermaid
flowchart LR
    Z["📝 Quiz Service<br/>Feign + LoadBalancer"] -- "request 1, 3, 5..." --> Q1["❓ Question Service<br/>:8080"]
    Z -- "request 2, 4, 6..." --> Q2["❓ Question Service<br/>:8081"]
    Q1 -. register .-> R["🗺 Eureka"]
    Q2 -. register .-> R
    Z -. lookup .-> R
```

Now call `GET /quiz/get/1` several times. In `QuestionController.getQuestionsFromId` the service prints its port:

```java
System.out.println(environment.getProperty("local.server.port"));
```

You'll see `8080` and `8081` alternating in the two consoles — that's **client-side load balancing (round-robin)** in action. 🎉

---

## 📝 Notes & Possible Improvements

Observations from scanning the code that are worth knowing:

- **Question Service port** – `question-service/application.yml` doesn't set `server.port`, so it uses Spring Boot's default **8080**. Consider setting it explicitly (e.g. `8081`) for clarity.
- **Spring Cloud version mismatch** – `question-service` uses `2026.0.0-SNAPSHOT` (with the Spring snapshot repo) while the other modules use `2026.0.0`. Aligning them to the release version is recommended.
- **Unused dependency** – `question-service` includes `spring-cloud-starter-openfeign` but doesn't make Feign calls. It can be removed.
- **Gateway routes** – the WebMVC gateway does not use the reactive `spring.cloud.gateway.discovery.locator.enabled` property, so routes are declared explicitly with `lb://` URIs under `spring.cloud.gateway.server.webmvc.routes`. **When you add a new service, add a route for it** in `api-gateway/src/main/resources/application.yml`.
- **Error handling** – `quizRepository.findById(id).get()` throws if the quiz doesn't exist; returning `404` would be friendlier. Similarly, `updateQuestion` returns an empty `Question` when not found.
- **Duplicated DTOs** – `QuestionWrapper` and `AnswerResponse` exist in both services. A shared library module could hold them (a trade-off against service independence).
- **Secrets** – DB credentials are in plain text in `application.yml`. Use environment variables or a **Spring Cloud Config Server** for real deployments.
- **Next steps** you could add:
  - 🛡 **Resilience4j** circuit breaker on Feign calls (handle Question Service downtime gracefully).
  - ⚙ **Config Server** for centralized configuration.
  - 🔍 **Micrometer Tracing + Zipkin** for distributed tracing across services.
  - 🐳 **Docker Compose** to start MySQL + all 4 services with one command.
  - 🔐 **Spring Security / JWT** at the API Gateway.
  - 🧪 Unit & integration tests.

---

## 🧭 TL;DR

```text
                    ┌──────────────────────┐
                    │   Client (Postman)   │
                    └──────────┬───────────┘
                               │ http://localhost:8765/{SERVICE-ID}/...
                               ▼
┌───────────────────────────────────────────────────────────────┐
│                     API Gateway  :8765                        │
└──────────────┬──────────────────────────────┬─────────────────┘
               │ route by service ID          │
               ▼                              ▼
     ┌──────────────────┐   Feign (by name)  ┌──────────────────┐
     │ Quiz Service     │ ─────────────────► │ Question Service │
     │ :8082            │                    │ :8080            │
     └────────┬─────────┘                    └────────┬─────────┘
              ▼                                       ▼
     ┌──────────────────┐                    ┌──────────────────┐
     │ MySQL            │                    │ MySQL            │
     │ quiz_service     │                    │ quizapp          │
     └──────────────────┘                    └──────────────────┘

  ┌─────────────────────────────────────────────────────────────┐
  │  Eureka Service Registry :8761                              │
  │  Gateway, Quiz Service and Question Service all REGISTER    │
  │  here, send HEARTBEATS, and LOOK UP each other by name.     │
  └─────────────────────────────────────────────────────────────┘
```

1. **Eureka** keeps a live list of every running service.
2. Every service **registers** itself there by name.
3. The **API Gateway** receives all client calls and forwards them to the right service by looking it up in Eureka.
4. The **Quiz Service** calls the **Question Service** by name using **Feign**, with automatic **load balancing**.
5. Each service owns **its own database**.
