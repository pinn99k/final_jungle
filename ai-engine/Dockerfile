FROM python:3.12-slim

WORKDIR /app

# 운영 서버에서는 외부로 대사를 보내지 않고 한국어 WAV를 만든다.
RUN apt-get update && apt-get install -y --no-install-recommends espeak-ng \
    && espeak-ng --voices=ko | grep -q ' ko ' \
    && rm -rf /var/lib/apt/lists/*

# 뜻을 비교하는 모델(bge-m3, MIT). 켤 때마다 받지 않게 이미지에 넣는다. 약 590MB다.
# 새로 생기는 폴더도 이 권한이 되므로, 실행하는 사용자(nobody)가 폴더를 열 수 있게 755로 둔다.
# 버전과 해시를 고정해, 받는 쪽의 파일이 바뀌면 빌드가 멈춘다.
ADD --chmod=755 --checksum=sha256:0826f8c1ab9edf1801db86c61919d4d108e8bfc0b809ec823ad366882ff0b77d \
    https://huggingface.co/Xenova/bge-m3/resolve/4de13258303883538bd53b696b452bf8099f0858/onnx/model_quantized.onnx \
    /models/bge-m3/model.onnx
ADD --chmod=755 --checksum=sha256:6710678b12670bc442b99edc952c4d996ae309a7020c1fa0096dd245c2faf790 \
    https://huggingface.co/Xenova/bge-m3/resolve/4de13258303883538bd53b696b452bf8099f0858/tokenizer.json \
    /models/bge-m3/tokenizer.json

COPY requirements.txt ./
RUN pip install --no-cache-dir -r requirements.txt
COPY app ./app

ENV PYTHONUNBUFFERED=1
# 모델을 돌리는 onnxruntime이 사용 기록을 Microsoft로 보내지 않게 한다
ENV ORT_DISABLE_TELEMETRY=1
EXPOSE 8000
USER nobody

CMD ["python", "-m", "app.main"]
