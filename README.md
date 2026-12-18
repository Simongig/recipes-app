# Kochbuch.io

## Bonjour mon ami

My name is Simon and I am a computer science masters student from Berlin. <br>
Kochbuch.io is a hobby project that tries to simplify my
efforts to digitalise my mother's (and also friend's) recipes.
I know it's shitty in some ways and if you try to delete my database by any kind of exploit do as you like. I would feel proud if you found the website and interacted with it in any way <3. <br>
But if you like the project and would like to contribute in any way hit me up on ICQ.<br>

If you are an employer who checks out my github out, I appreciate the effort! I hope at least you like the README :cat:

The site is reachable via <a href="https://kochbuch.io">kochbuch.io</a>

For all of you unemployed people that found this repo and want to recreate it, here is the guide:

---

## Development Setup

### Prerequisites

- **Java 25** — [Download](https://adoptium.net/)
- **Maven** — usually bundled with your IDE, or install via your package manager
- **Node.js + npm** — [Download](https://nodejs.org/) (LTS is fine)
- **Docker + Docker Compose** — [Download](https://www.docker.com/)

### 1. Start the database

The dev setup uses a local MongoDB instance via Docker:

```bash
docker compose up -d
```

This starts MongoDB on port `27017` and seeds it with the init scripts in `scripts/`.

### 2. Start the backend

I use the VS Code Spring Boot extension for development. You just need to click "Start with Profile" and select the "dev" profile. 
Alternatively you can use this in the cmd:

```bash
cd backend
mvn spring-boot:run -Dspring-boot.run.profiles=dev
```

The backend runs on `http://localhost:8080`. The dev profile connects to the local MongoDB and uses a dummy JWT secret — no extra config needed.

### 3. Start the frontend

```bash
cd frontend
npm install
npm run serve
```

The frontend dev server runs on `http://localhost:8081` and proxies all `/api` requests to the backend, so both need to be running. Changes to `.vue` files reload automatically.

---

## Production Setup

On the server you only need **Docker** and **Docker Compose** installed. The images are pulled from Docker Hub.

Create a `.env` file next to `docker-compose.prod.yml` with the following variables (you can also copy the .env.example file for reference):

```env
MONGODB_URI=mongodb+srv://<user>:<password>@<cluster>/kochbuch
MONGODB_DATABASE=kochbuch
JWT_SECRET=<your-secret>
```

Then start everything with:

```bash
docker compose -f docker-compose.prod.yml up -d
```

The frontend container handles SSL via Certbot/Let's Encrypt and listens on ports `80` and `443`.

### Logs

Every container logs to stdout. Docker keeps the logs per container and rotates them (max. 7 × 20 MB per container, see `docker-compose.prod.yml`). Run these commands next to `docker-compose.prod.yml`:

```bash
# Is every container up? A container that restarts again and again has crashed.
docker compose -f docker-compose.prod.yml ps

# All services together, with timestamps (Ctrl+C to stop)
docker compose -f docker-compose.prod.yml logs -f -t --tail 200

# Only one part: backend (Spring Boot), frontend (nginx) or certbot
docker compose -f docker-compose.prod.yml logs -t --since 1h backend

# Backend errors with stack traces
docker compose -f docker-compose.prod.yml logs backend | grep -A 20 -E "ERROR|Exception"

# Requests that failed with a 5xx status
docker compose -f docker-compose.prod.yml logs frontend | grep -E '" 5[0-9]{2} '
```

Where to look:

| Symptom | Check |
|---------|-------|
| Site does not load at all / SSL error | `frontend` (nginx), then `certbot` |
| Page loads, but data or login fails (5xx on `/api/...`) | `frontend` shows the failed request, then `backend` shows the cause |
| nginx line shows `urt=-` with status 502/504 | backend is down or too slow: `ps` and `backend` logs |
| Image upload fails | `backend` (R2 storage) and the size limit in `frontend/nginx.conf` |

Each nginx request line ends with `rt=` (total time) and `urt=` (backend time) in seconds.

**Logs from before a deploy:** a deploy recreates the containers, and that deletes their Docker logs. The deploy workflow therefore saves all logs first to `/srv/recipes-app/logs/<date>_<time>.log.gz` (one file per deploy, deleted after 90 days). A restart or crash does not delete logs. A manual `docker compose down` does, so save them first if you need them.

```bash
ls -lh /srv/recipes-app/logs
zless /srv/recipes-app/logs/2026-12-18_14-00-00.log.gz
zgrep -E "ERROR|Exception" /srv/recipes-app/logs/*.log.gz
```
