FROM python:3.12-slim

WORKDIR /app

# 운영 서버에서는 외부로 대사를 보내지 않고 한국어 WAV를 만든다.
RUN apt-get update && apt-get install -y --no-install-recommends espeak-ng \
    && espeak-ng --voices=ko | grep -q ' ko ' \
    && rm -rf /var/lib/apt/lists/*

COPY requirements.txt ./
RUN pip install --no-cache-dir -r requirements.txt
COPY app ./app

# AI에 쓴 돈을 적어 두는 곳. 볼륨을 이어도 nobody가 쓸 수 있게 주인을 정해 둔다.
RUN mkdir /spent && chown nobody /spent

ENV PYTHONUNBUFFERED=1
# 모델을 돌리는 onnxruntime이 사용 기록을 Microsoft로 보내지 않게 한다
ENV ORT_DISABLE_TELEMETRY=1
EXPOSE 8000
USER nobody

CMD ["python", "-m", "app.main"]
