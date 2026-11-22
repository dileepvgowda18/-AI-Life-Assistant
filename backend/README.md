# AI Life Assistant Python Backend

Stage 1 provides local Flask endpoints for health checks and Gemini text chat.
The Android app is not modified in this stage.

## Prerequisites

- Windows 11
- Python 3.12
- An internet connection
- A Gemini API key from Google AI Studio

## Create and activate a virtual environment

From the Android project root:

```powershell
cd backend
py -3.12 -m venv .venv
.venv\Scripts\Activate.ps1
python -m pip install --upgrade pip
python -m pip install -r requirements.txt
```

If PowerShell blocks activation, run this once in the current terminal:

```powershell
Set-ExecutionPolicy -Scope Process -ExecutionPolicy Bypass
.venv\Scripts\Activate.ps1
```

## Configure the API key

Copy the example file:

```powershell
Copy-Item .env.example .env
```

Open `.env` and replace `your_gemini_api_key_here` with your own key.
Keep `.env` private. It is ignored by Git.

Optionally, change `GEMINI_MODEL`. The default is `gemini-3.8-flash`.

## Run locally

```powershell
python app.py
```

The server listens on `0.0.0.0:5000`. Use it only on a trusted local network.

Health check:

```powershell
Invoke-RestMethod -Uri http://127.0.0.1:5000/health
```

Chat without a configured key:

```powershell
Invoke-RestMethod -Method Post -Uri http://127.0.0.1:5000/chat `
  -ContentType "application/json" `
  -Body '{"message":"Hello"}'
```

After configuring `.env`, restart the server and use the chat command again.

For testing from a physical Android phone, both devices must be on the same
Wi-Fi network. Find your Windows IPv4 address with `ipconfig`, allow TCP port
5000 only through a private-network Windows Firewall rule if prompted, and use:

```text
http://YOUR_WINDOWS_IPV4:5000
```

Do not expose port 5000 to the public internet.

## Run tests

```powershell
python -m pytest -q
```
