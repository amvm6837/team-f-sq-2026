# Runner de las pruebas de sistema (REQ-04): el mismo stack del Lab 3 (Python 3.12, pytest, requests,
# Selenium) dentro de un contenedor, para que solo haga falta Docker Desktop (como en D2).
# Chromium y chromedriver vienen del mismo paquete de Debian, así que sus versiones coinciden y
# Selenium Manager no descarga nada (SE_CHROMEDRIVER/SE_CHROME los fija).
FROM python:3.12-slim-bookworm

RUN apt-get update \
 && apt-get install -y --no-install-recommends chromium chromium-driver fonts-dejavu-core \
 && rm -rf /var/lib/apt/lists/*

ENV CHROME_BINARY=/usr/bin/chromium \
    CHROMEDRIVER=/usr/bin/chromedriver \
    PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1

COPY requirements.txt /tmp/requirements.txt
RUN pip install --no-cache-dir -r /tmp/requirements.txt && rm /tmp/requirements.txt
