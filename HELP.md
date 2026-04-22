# 📝 Project Run Manual: Aktywny Obywatel

## Prerequisites
1.  Download and install [**Docker Desktop**](https://www.docker.com/products/docker-desktop/).
2.  Open **Docker Desktop** and ensure it's running.
3.  **Environment Setup:**
    * The **`.env`** file containing secrets will be sent to you separately. Place it in the root directory.
    * **Note on SendGrid:** Currently, the `SENDGRID_API_KEY` is required in `.env` to start the application, but you can use a dummy value (e.g., `SENDGRID_API_KEY=temporary`) for now. This service will soon be replaced by **Java Mail Sender (Gmail SMTP)**.

---

## Launching the Application (3 Ways)

### 1. Using an IDE (IntelliJ IDEA)
This method launches and manages all services directly within your IDE.

1.  Open the project and navigate to **`docker-compose.yml`**.
2.  Launch all services using the **green arrows** (Run) next to the `services:` line.
3.  On the bottom left of the IDE, click the **Services** or **Docker** tab.
4.  Verify that the containers (**`aktywny-postgres`**, **`aktywny-minio`**, **`aktywny-app`**) are running and healthy.

### 2. Manually (Recommended for initial setup)
This uses the terminal to start everything, including building the app image.

1.  Open your terminal in the root directory.
2.  Run the command:
    ```bash
    docker compose up --build
    ```
    *(The `--build` flag ensures the app is compiled from your latest local code.)*

### 3. Mixed Mode: DB & MinIO in Docker + App Locally
Ideal for fast development (avoids waiting for Docker builds when you change Java code).

1.  Start only the infrastructure via terminal:
    ```bash
    docker compose up -d postgres minio
    ```
2.  Launch the Spring Boot application by running the main class in the **`web`** module from your IDE.
3.  The app will connect to `localhost:5432` and `localhost:9000` as configured in `application.properties`.

---

## 📦 Accessing Services

### 🐘 PostgreSQL Database
* **Host:** `localhost:5432`
* **Database:** `aktywny_obywatel`
* **User/Pass:** `admin` / `secret`

### ☁️ MinIO (Object Storage)
MinIO stores file attachments for complaints.
* **Web Console:** [http://localhost:9001](http://localhost:9001)
* **API Endpoint:** `http://localhost:9000`
* **Credentials:**
    * **User:** `minioadmin`
    * **Password:** `minioadmin123`
* ~~**Important:** On the first run, log into the Web UI, go to **Buckets**, and ensure the `complaints-attachments` bucket exists. If it doesn't appear automatically, create it manually so file uploads work correctly.~~

---

## 🛠️ Rebuilding/Updating

### 1. Updating Application Code
If you change the Java code and are running the app via Docker, rebuild the container:
```bash
docker compose up -d --build app
```

### 2. Database Migrations (Flyway)
Migrations are handled **automatically** by the application on startup (`spring.flyway.enabled=true`). If you add new `.sql` scripts to `db/migration`:
1.  Restart the application (or the `aktywny-app` container).
2.  The app will detect and apply the new scripts to the database.

### 3. Full Reset (Hard Reset)
To completely wipe the database and deleted files to start fresh, remove the volumes:
```bash
docker compose down -v
docker compose up --build
```
*(The `-v` flag permanently deletes the persistent data from Postgres and MinIO).*