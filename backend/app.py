import os
import re
import time
from datetime import datetime
from pathlib import Path
from typing import Any
from zoneinfo import ZoneInfo

import httpx
from dotenv import load_dotenv
from flask import Flask, jsonify, request
from google import genai
from google.genai import errors, types


MAX_MESSAGE_LENGTH = 4000
DEFAULT_MODEL = "gemini-3.8-flash"
REQUEST_TIMEOUT_MS = 30_000
MAX_RETRY_ATTEMPTS = 3
RETRYABLE_STATUS_CODES = {429, 500, 502, 503, 504}
RETRY_BACKOFF_SECONDS = (1, 2, 4)
INDIA_TIMEZONE = ZoneInfo("Asia/Kolkata")


def current_india_time_context() -> str:
    now = datetime.now(INDIA_TIMEZONE)
    return (
        "You have been provided with the current date and time by the application. "
        "You MUST use this information when answering questions about today's date, "
        "current time, yesterday, tomorrow, weekdays and current year. "
        "You do not need external internet access to answer these questions. "
        "Never claim that you cannot access the current date when this information "
        "is provided.\n"
        f"Supplied current date: {now.strftime('%Y-%m-%d')}. "
        f"Day of the week: {now.strftime('%A')}. "
        f"Current time: {now.strftime('%H:%M:%S')} IST "
        f"(timezone: Asia/Kolkata, abbreviation: {now.tzname() or 'IST'}). "
        "Always use the supplied value instead of guessing or using outdated "
        "training information."
    )


def safe_exception_detail(exception: Exception, api_key: str) -> str:
    detail = str(exception).replace(api_key, "<REDACTED>")
    detail = re.sub(r"AIza[A-Za-z0-9_-]+", "<REDACTED>", detail)
    detail = re.sub(r"(?i)(api[_-]?key|bearer)\s*[:=]\s*\S+", "<REDACTED>", detail)
    return " ".join(detail.split())[:500]


def safe_exception_summary(exception: Exception, api_key: str) -> str:
    detail = safe_exception_detail(exception, api_key)
    response_json = getattr(exception, "response_json", None)
    if isinstance(response_json, dict):
        error = response_json.get("error")
        if isinstance(error, dict):
            message = error.get("message")
            if isinstance(message, str) and message.strip():
                detail = message.strip()
                detail = detail.replace(api_key, "<REDACTED>")
                detail = re.sub(r"AIza[A-Za-z0-9_-]+", "<REDACTED>", detail)
    return " ".join(detail.split())[:500]


def exception_status_code(exception: Exception) -> int | None:
    status_code = getattr(exception, "status_code", None)
    if status_code is None:
        status_code = getattr(exception, "code", None)
    return status_code if isinstance(status_code, int) else None


def is_retryable_exception(exception: Exception) -> bool:
    status_code = exception_status_code(exception)
    if status_code in RETRYABLE_STATUS_CODES:
        return True
    return isinstance(
        exception,
        (
            TimeoutError,
            httpx.TimeoutException,
            httpx.NetworkError,
        ),
    )


def generate_gemini_response(
    api_key: str,
    model: str,
    message: str,
) -> Any:
    client = genai.Client(
        api_key=api_key,
        http_options=types.HttpOptions(timeout=REQUEST_TIMEOUT_MS),
    )
    system_instruction = current_india_time_context()
    generation_config = types.GenerateContentConfig(
        system_instruction=system_instruction,
    )

    last_exception: Exception | None = None
    for retry_number in range(MAX_RETRY_ATTEMPTS + 1):
        try:
            return client.models.generate_content(
                model=model,
                contents=message,
                config=generation_config,
            )
        except (
            errors.ClientError,
            errors.ServerError,
            TimeoutError,
            httpx.TimeoutException,
            httpx.NetworkError,
        ) as exception:
            last_exception = exception
            if not is_retryable_exception(exception):
                raise
            if retry_number >= MAX_RETRY_ATTEMPTS:
                raise
            time.sleep(RETRY_BACKOFF_SECONDS[retry_number])

    if last_exception is not None:
        raise last_exception
    raise RuntimeError("Gemini request ended without a response.")


def gemini_error_response(
    exception: Exception,
    model: str,
) -> tuple[dict[str, str], int]:
    status_code = getattr(exception, "status_code", None)
    if status_code is None:
        status_code = getattr(exception, "code", None)

    if status_code == 401:
        category = "authentication_error"
        message = "Gemini authentication failed. Check GEMINI_API_KEY in backend/.env."
        http_status = 502
    elif status_code == 403:
        category = "permission_error"
        message = "Gemini rejected the request due to API key permissions."
        http_status = 502
    elif status_code == 429:
        category = "quota_or_rate_limit"
        message = "The AI service is busy or has reached its usage limit. Please try again later."
        http_status = 429
    elif status_code == 404:
        category = "model_not_found"
        message = (
            f"The Gemini model '{model}' is unavailable. "
            "Set GEMINI_MODEL to an available model such as gemini-3.8-flash."
        )
        http_status = 502
    elif status_code == 400:
        category = "invalid_request"
        message = "Gemini rejected the request configuration."
        http_status = 502
    elif isinstance(status_code, int) and status_code >= 500:
        category = "gemini_service_error"
        message = "The AI service is temporarily unavailable. Please try again shortly."
        http_status = 502
    else:
        category = "unexpected_gemini_error"
        message = "The AI service could not complete your request. Please try again."
        http_status = 502

    return {
        "error": message,
        "error_type": category,
        "http_status": str(status_code) if status_code is not None else "unknown",
    }, http_status


def create_app() -> Flask:
    backend_dir = Path(__file__).resolve().parent
    load_dotenv(backend_dir / ".env")

    app = Flask(__name__)

    @app.get("/health")
    def health() -> tuple[Any, int]:
        api_key = os.getenv("GEMINI_API_KEY", "").strip()
        model = os.getenv("GEMINI_MODEL", DEFAULT_MODEL).strip() or DEFAULT_MODEL
        return jsonify(
            {
                "status": "running",
                "gemini_configured": bool(api_key),
                "model": model,
            }
        ), 200

    @app.post("/chat")
    def chat() -> tuple[Any, int]:
        if not request.is_json:
            return jsonify({"error": "Content-Type must be application/json."}), 400

        body = request.get_json(silent=True)
        if not isinstance(body, dict):
            return jsonify({"error": "Request body must be a JSON object."}), 400

        message = body.get("message")
        if not isinstance(message, str):
            return jsonify({"error": "The 'message' field is required and must be text."}), 400

        message = message.strip()
        if not message:
            return jsonify({"error": "The 'message' field cannot be empty."}), 400
        if len(message) > MAX_MESSAGE_LENGTH:
            return jsonify(
                {
                    "error": (
                        f"The 'message' field must be {MAX_MESSAGE_LENGTH} "
                        "characters or fewer."
                    )
                }
            ), 400

        api_key = os.getenv("GEMINI_API_KEY", "").strip()
        if not api_key:
            return jsonify(
                {
                    "error": (
                        "Gemini API key is not configured. "
                        "Create backend/.env using backend/.env.example."
                    )
                }
            ), 503

        model = os.getenv("GEMINI_MODEL", DEFAULT_MODEL).strip() or DEFAULT_MODEL

        try:
            response = generate_gemini_response(api_key, model, message)
            text = getattr(response, "text", None)
            if not isinstance(text, str) or not text.strip():
                return jsonify(
                    {"error": "Gemini returned no text response. Please try again."}
                ), 502
            return jsonify({"response": text.strip()}), 200
        except (errors.ClientError, errors.ServerError) as exception:
            status_code = getattr(exception, "status_code", None)
            if status_code is None:
                status_code = getattr(exception, "code", None)
            detail = safe_exception_summary(exception, api_key)
            app.logger.warning(
                "Gemini request failed: type=%s status=%s model=%s detail=%s",
                type(exception).__name__,
                status_code,
                model,
                detail,
            )
            body, http_status = gemini_error_response(exception, model)
            body["gemini_detail"] = detail
            return jsonify(body), http_status
        except (TimeoutError, httpx.TimeoutException, httpx.NetworkError) as exception:
            detail = safe_exception_detail(exception, api_key)
            app.logger.warning(
                "Gemini request timed out or lost network connectivity: type=%s model=%s detail=%s",
                type(exception).__name__,
                model,
                detail,
            )
            body = {
                "error": (
                    "The AI service timed out. "
                    "Please check your connection and try again."
                ),
                "error_type": "timeout_or_network_error",
                "http_status": "timeout",
            }
            body["gemini_detail"] = detail
            return jsonify(body), 504
        except Exception as exception:
            detail = safe_exception_detail(exception, api_key)
            app.logger.warning(
                "Gemini request failed: type=%s model=%s detail=%s",
                type(exception).__name__,
                model,
                detail,
            )
            body = {
                "error": "Gemini could not process the request.",
                "error_type": "unexpected_gemini_error",
            }
            return jsonify(body), 502

    return app


app = create_app()


if __name__ == "__main__":
    app.run(host="0.0.0.0", port=5000, debug=False)
