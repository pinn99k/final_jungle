# 영상 송출 · 판정용 음성 아키텍처 (T01 · T02)

상태: 제안 (2026-12-22, 국환)
관련: [ADR-0006](../adr/0006-streaming-architecture.md) · [ADR-0007](../adr/0007-audio-split-path.md) · [ADR-0002](../adr/0002-correction-timing.md)

## 데이터 흐름

```mermaid
flowchart LR
    subgraph Host["쇼호스트 브라우저"]
      A["카메라 · 마이크"] --> B["공유 MediaStream / 음성 처리"]
      B --> C["IVS Web Broadcast SDK"]
      B --> D["AudioWorklet / PCM"]
    end
    subgraph Video["영상 경로 · 관리형"]
      C -->|"영상 + 음성"| E["AWS IVS Low-Latency"]
      E -->|"저지연 영상 재생"| F["시청자 / IVS Player SDK"]
    end
    subgraph Analyze["음성 판정 경로"]
      D -->|"PCM / WSS"| G["ALB + ACM"]
      G --> H["Python AI 서비스 / STT 수신·연동"]
      H -->|"실시간 음성"| I["AWS 관리형 STT (T05 선정)"]
      I -->|"전사 결과"| J["Python 3단계 판정 엔진"]
      H -.->|"세션·타임스탬프 관리"| J
      J -->|"판정·근거 이벤트 (T18)"| K["Spring Boot / engine"]
    end
    K -->|"즉시 호스트 경고"| Host
    K -->|"주의·정정 (T04 동기화)"| F
    K --> L["운영자 관제·승인·감사"]
```

## 선택한 이유

| 구성 | 이유 |
|---|---|
| IVS Low-Latency + Web Broadcast SDK / Player SDK | 자체 영상 배포 인프라 대신 웹 기반 송출·재생을 관리형 서비스로 구성해 관리 엔진 개발에 집중한다. |
| 공유 마이크 + AudioWorklet | 방송 중 사용하는 음성을 동일 입력에서 분기하고 재생 버퍼 이전에 판정용 음성을 확보한다. |
| PCM + WSS | 캡처 음성을 직렬 전송하며 세션·순번·샘플 시각을 추적해 누락과 재연결을 관리한다. |
| ALB + ACM (배포 초안) | TLS 기반 음성 연결을 AI 서비스로 라우팅한다 (T19 배치 검토). |
| Python AI 서버의 STT 모듈 | 수신·STT 호출·전사 이벤트·AI 판정을 같은 AI 서비스 영역에 두어 불필요한 별도 STT EC2를 두지 않는다. |
| AWS 관리형 스트리밍 STT | 자체 Whisper GPU 추론 운영 부담을 줄인다. 구체 서비스 및 청킹은 T05 검증 후 확정한다. |
| Spring Boot backend/engine | 판정 결과를 운영 정책에 적용하여 경고·정정·사건·감사 로그를 관리하며 금전·제재는 운영자 승인으로 제한한다. |
| 경고 이벤트 및 재생 시점 동기화 | 호스트에는 즉시 경고하고 시청자는 해당 발언과 정정 안내를 연결할 수 있도록 재생 시점 기준 구현을 검증한다 (T04). |

## 책임 경계

- 국환 (T01·T02·T04): IVS 웹 송출/재생, 동일 음성 분기, 포맷·전송·세션·시각 동기화 검증.
- 도영 (T05): AWS STT 서비스·발화 청킹·전사 정확도와 지연, AI 판정 최적화.
- 백엔드/인프라 담당과 협의 (T18·T19·T21): 이벤트·엔드포인트, 배치·권한·TLS, 부하 시나리오와 측정 기준.

> 그림의 논리적 경계는 제안이며 서버 대수, 엔드포인트, 이벤트 스키마 및 실제 STT 서비스는 별도 결정에 따른다. 관리 엔진 장애 시 영상·주문은 지속하며, 인식되지 않은 음성까지 보호할 수 있다고 주장하지 않는다.
