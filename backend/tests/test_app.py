from unittest.mock import patch

import pytest
import httpx
from google.genai import errors

from app import create_app, current_india_time_context


@pytest.fixture()
def client(monkeypatch):
    monkeypatch.delenv("GEMINI_API_KEY", raising=False)
    monkeypatch.delenv("GEMINI_MODEL", raising=False)
    with patch("app.load_dotenv"):
        app = create_app()
    app.config["TESTING"] = True
    return app.test_client()


def test_health_reports_backend_running(client):
    response = client.get("/health")
    assert response.status_code == 200
    body = response.get_json()
    assert body["status"] == "running"
    assert body["gemini_configured"] is False


def test_india_time_context_is_dynamic_and_complete():
    instruction = current_india_time_context()

    assert "You MUST use this information" in instruction
    assert "today's date" in instruction
    assert "Never claim that you cannot access the current date" in instruction
    assert "Supplied current date:" in instruction
    assert "Day of the week:" in instruction
    assert "Current time:" in instruction
    assert "IST" in instruction
    assert "Asia/Kolkata" in instruction
    assert "current time, yesterday, tomorrow, weekdays and current year" in instruction
    assert "Always use the supplied value" in instruction
    assert "outdated" in instruction


def test_chat_requires_json(client):
    response = client.post("/chat")
    assert response.status_code == 400
    assert "Content-Type" in response.get_json()["error"]


@pytest.mark.parametrize(
    ("payload", "error_text"),
    [
        ({}, "required"),
        ({"message": ""}, "cannot be empty"),
        ({"message": 123}, "must be text"),
    ],
)
def test_chat_validates_message(client, payload, error_text):
    response = client.post("/chat", json=payload)
    assert response.status_code == 400
    assert error_text in response.get_json()["error"]


def test_chat_reports_missing_key(client):
    response = client.post("/chat", json={"message": "Hello"})
    assert response.status_code == 503
    assert "API key" in response.get_json()["error"]


def test_chat_returns_gemini_response(client, monkeypatch):
    monkeypatch.setenv("GEMINI_API_KEY", "test-placeholder-key")
    class MockResponse:
        text = "Hello from Gemini"

    class MockModels:
        @staticmethod
        def generate_content(model, contents, config=None):
            assert model == "gemini-3.8-flash"
            assert contents == "Hello"
            assert config is not None
            instruction = str(config.system_instruction)
            assert "Asia/Kolkata" in instruction or "IST" in instruction
            assert "You MUST use this information" in instruction
            assert "Never claim that you cannot access the current date" in instruction
            return MockResponse()

    class MockClient:
        def __init__(self, api_key, http_options):
            assert api_key == "test-placeholder-key"
            self.models = MockModels()

    with patch("app.genai.Client", MockClient), patch("app.time.sleep"):
        response = client.post("/chat", json={"message": "Hello"})

    assert response.status_code == 200
    assert response.get_json() == {"response": "Hello from Gemini"}


@pytest.mark.parametrize(
    ("status_code", "error_type", "response_status"),
    [
        (401, "authentication_error", 502),
        (403, "permission_error", 502),
        (429, "quota_or_rate_limit", 429),
        (404, "model_not_found", 502),
        (500, "gemini_service_error", 502),
        (503, "gemini_service_error", 502),
        (504, "gemini_service_error", 502),
    ],
)
def test_chat_reports_safe_gemini_errors(
    client,
    monkeypatch,
    status_code,
    error_type,
    response_status,
):
    monkeypatch.setenv("GEMINI_API_KEY", "test-placeholder-key")

    class MockModels:
        @staticmethod
        def generate_content(model, contents, config=None):
            raise errors.ClientError(
                status_code,
                {"error": {"message": "test error for test-placeholder-key"}},
            )

    class MockClient:
        def __init__(self, api_key, http_options):
            assert api_key == "test-placeholder-key"
            self.models = MockModels()

    with patch("app.genai.Client", MockClient), patch("app.time.sleep"):
        response = client.post("/chat", json={"message": "Hello"})

    body = response.get_json()
    assert response.status_code == response_status
    assert body["error_type"] == error_type
    assert "test-placeholder-key" not in str(body)


def test_chat_retries_retryable_503_then_succeeds(client, monkeypatch):
    monkeypatch.setenv("GEMINI_API_KEY", "test-placeholder-key")
    calls = {"count": 0}

    class MockResponse:
        text = "Recovered"

    class MockModels:
        @staticmethod
        def generate_content(model, contents, config=None):
            calls["count"] += 1
            if calls["count"] < 3:
                raise errors.ServerError(
                    503,
                    {"error": {"message": "temporary capacity issue"}},
                )
            return MockResponse()

    class MockClient:
        def __init__(self, api_key, http_options):
            assert http_options.timeout == 30_000
            self.models = MockModels()

    sleeps = []
    with patch("app.genai.Client", MockClient), patch(
        "app.time.sleep", side_effect=sleeps.append
    ):
        response = client.post("/chat", json={"message": "Hello"})

    assert response.status_code == 200
    assert response.get_json() == {"response": "Recovered"}
    assert calls["count"] == 3
    assert sleeps == [1, 2]


def test_chat_does_not_retry_authentication_error(client, monkeypatch):
    monkeypatch.setenv("GEMINI_API_KEY", "test-placeholder-key")
    calls = {"count": 0}

    class MockModels:
        @staticmethod
        def generate_content(model, contents, config=None):
            calls["count"] += 1
            raise errors.ClientError(
                401,
                {"error": {"message": "invalid API key"}},
            )

    class MockClient:
        def __init__(self, api_key, http_options):
            self.models = MockModels()

    sleeps = []
    with patch("app.genai.Client", MockClient), patch(
        "app.time.sleep", side_effect=sleeps.append
    ):
        response = client.post("/chat", json={"message": "Hello"})

    assert response.status_code == 502
    assert response.get_json()["error_type"] == "authentication_error"
    assert calls["count"] == 1
    assert sleeps == []


def test_chat_retries_timeout_then_reports_service_error(client, monkeypatch):
    monkeypatch.setenv("GEMINI_API_KEY", "test-placeholder-key")
    calls = {"count": 0}

    class MockModels:
        @staticmethod
        def generate_content(model, contents, config=None):
            calls["count"] += 1
            raise httpx.ReadTimeout("Gemini timed out")

    class MockClient:
        def __init__(self, api_key, http_options):
            self.models = MockModels()

    sleeps = []
    with patch("app.genai.Client", MockClient), patch(
        "app.time.sleep", side_effect=sleeps.append
    ):
        response = client.post("/chat", json={"message": "Hello"})

    assert response.status_code == 504
    assert calls["count"] == 4
    assert sleeps == [1, 2, 4]
    assert response.get_json()["error_type"] == "timeout_or_network_error"
