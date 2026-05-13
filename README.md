# Job Tracker

A self-hosted job application tracker with optional Gmail integration. Track every application you send, visualise your funnel, and auto-import confirmation emails from Gmail — all stored locally on your machine.

![Views: Table, Kanban, Stats](https://placehold.co/800x400?text=Table+%7C+Kanban+%7C+Stats+views)

---

## Features

- **Table view** — sortable, filterable list with bulk delete
- **Kanban view** — drag-free status columns (Applied → Phone Screen → Technical → On-site → Offer / Rejected / Ghosted)
- **Stats view** — applications per week chart, funnel chart, resume effectiveness table, follow-up reminders
- **Gmail sync** — auto-imports job application confirmation emails; skips duplicates
- **Switch Gmail account** — disconnect and re-authenticate with any Google account
- **Local storage** — H2 file database, nothing leaves your machine

---

## Requirements

| Tool | Version |
|------|---------|
| Java | 21+ |
| Maven | 3.8+ |

---

## Quick Start

### 1. Clone the repo

```bash
git clone https://github.com/your-username/job-tracker.git
cd job-tracker
```

### 2. Build

```bash
mvn clean package -DskipTests
```

### 3. Run

```bash
java -jar target/job-tracker-1.0.0.jar
```

Open **http://localhost:8080** in your browser.

> Data is stored at `~/.job-tracker/` (created automatically on first run).

---

## Gmail Integration (optional)

Enabling Gmail lets the app scan your inbox for job application confirmation emails and import them automatically.

### Step 1 — Create a Google Cloud project

1. Go to [console.cloud.google.com](https://console.cloud.google.com)
2. Click **New Project** → name it anything (e.g. `Job Tracker`) → **Create**
3. Select the new project from the top dropdown

### Step 2 — Enable the Gmail API

1. Navigate to **APIs & Services → Library**
2. Search for **Gmail API** and click **Enable**

### Step 3 — Configure the OAuth consent screen

1. Go to **APIs & Services → OAuth consent screen**
2. Choose **External** → **Create**
3. Fill in:
   - App name: `Job Tracker` (or anything you like)
   - User support email: your email address
   - Developer contact: your email address
4. Click **Save and Continue** through all remaining steps
5. On the **Test users** page, add the Gmail address you want to sync
6. Click **Back to Dashboard**

### Step 4 — Create OAuth credentials

1. Go to **APIs & Services → Credentials**
2. Click **+ Create Credentials → OAuth client ID**
3. Application type: **Web application**
4. Under **Authorized redirect URIs**, add:
   ```
   http://localhost:8080/api/gmail/callback
   ```
5. Click **Create**, then **Download JSON** on the confirmation dialog

### Step 5 — Place the credentials file

Create the data directory and drop the downloaded file there:

```bash
# Linux / macOS
mkdir -p ~/.job-tracker
cp ~/Downloads/client_secret_*.json ~/.job-tracker/credentials.json

# Windows (PowerShell)
New-Item -ItemType Directory -Force "$env:USERPROFILE\.job-tracker"
Copy-Item "$env:USERPROFILE\Downloads\client_secret_*.json" "$env:USERPROFILE\.job-tracker\credentials.json"
```

### Step 6 — Connect in the app

1. Start the app and open **http://localhost:8080**
2. Click **✉ Connect Gmail** in the top-right corner
3. Sign in with your Google account and grant read-only access
4. You'll be redirected back — the button changes to **↻ Sync Gmail**
5. Click **↻ Sync Gmail** to import matching emails

> To switch accounts later, click your connected email address → **Switch account**.

---

## How email detection works

The app searches for emails whose subjects match patterns like:

```
subject:"thank you for applying"
subject:"application received"
subject:"your application to"
subject:"application confirmation"
subject:"we received your application"
... (and several more)
```

It extracts the **company name** from the subject line (e.g. `"Your application to Acme Corp"` → `Acme Corp`) and the **role** where present. Duplicate emails (already imported) are skipped automatically.

---

## Data storage

Everything lives in `~/.job-tracker/` on your machine:

```
~/.job-tracker/
├── credentials.json      ← Google OAuth client credentials (you place this)
├── tokens/               ← OAuth access/refresh tokens (auto-generated)
└── db/
    ├── jobtracker.mv.db  ← H2 database (your application records)
    └── jobtracker.trace.db
```

**To reset all data**, delete `~/.job-tracker/` and restart the app.

> `credentials.json` and `tokens/` are excluded from git by `.gitignore` and are never committed.

---

## Keyboard shortcuts

| Key | Action |
|-----|--------|
| `N` | New application |
| `Esc` | Close modal |
| `1` | Table view |
| `2` | Kanban view |
| `3` | Stats view |

---

## Tech stack

| Layer | Technology |
|-------|-----------|
| Backend | Spring Boot 3.2.5, Spring Data JPA |
| Database | H2 (file-based, embedded) |
| Gmail | Google Gmail API v1, OAuth 2.0 |
| Frontend | Vanilla JS, HTML5, CSS3 |
| Charts | Chart.js 4.4 |
| Build | Maven 3, Java 21 |

---

## License

MIT
