FROM python:3.12-slim

WORKDIR /app

COPY pyproject.toml ./
COPY app ./app

ENV PYTHONUNBUFFERED=1
EXPOSE 8000

CMD ["python", "-m", "app.main"]
