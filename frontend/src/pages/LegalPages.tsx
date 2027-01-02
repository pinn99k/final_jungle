import type { ReactNode } from "react";
import { Link } from "react-router";
import { TERMS_VERSION } from "../api/auth";
import { CONTACT, OPERATOR, PRIVACY_OFFICER } from "../app/operator";
import { koreanDay } from "../ui/format";
import { FOCUS, PageTitle } from "../ui/parts";

/** 처리방침의 버전과 시행일. 내용을 바꾸면 함께 바꾼다. */
const PRIVACY_VERSION = "2027-01-02";

const LINK = `underline ${FOCUS}`;

/** 이용약관. 내용을 바꾸면 TERMS_VERSION을 서버와 함께 바꾼다. */
export function TermsPage() {
  return (
    <Document title="이용약관" version={TERMS_VERSION}>
      <Section title={`제1조 ${OPERATOR}는 어떤 곳인가요`}>
        <ol>
          <li>
            {OPERATOR}는 방송을 보면서 상품을 살 수 있는 라이브 커머스
            서비스입니다. {OPERATOR}(이하 '운영팀')가 운영합니다.
          </li>
          <li>
            {OPERATOR}는 교육 과정에서 만든 서비스입니다.{" "}
            <strong>
              결제는 테스트 결제라 실제 돈이 나가지 않으며, 상품은 실제로
              배송되지 않습니다.
            </strong>
          </li>
        </ol>
      </Section>
      <Section title="제2조 약관의 효력과 변경">
        <ol>
          <li>이 약관은 가입할 때 동의하면 효력이 생깁니다.</li>
          <li>
            약관을 바꾸면 시행하기 7일 전부터 서비스 화면에 알립니다. 회원에게
            불리하게 바꾸면 30일 전부터 알립니다.
          </li>
          <li>바뀐 약관에 동의하지 않으면 탈퇴할 수 있습니다.</li>
        </ol>
      </Section>
      <Section title="제3조 가입과 계정">
        <ol>
          <li>
            이메일, 비밀번호, 닉네임을 적고 이 약관에 동의하면 소비자로
            가입됩니다.
          </li>
          <li>만 14세 이상만 가입할 수 있습니다.</li>
          <li>
            남의 이메일을 쓰거나 다른 사람인 척하는 닉네임을 쓰면 안 됩니다.
          </li>
          <li>
            비밀번호는 회원이 관리합니다. 다른 사람이 쓰는 것 같으면 비밀번호를
            바꾸고 운영팀에 알려 주세요.
          </li>
        </ol>
      </Section>
      <Section title="제4조 파는 곳">
        <ol>
          <li>
            {OPERATOR}는 기업과 소비자의 거래를 중개하며,{" "}
            <strong>상품을 파는 당사자가 아닙니다.</strong> 파는 곳은 상품마다
            적힌 기업입니다.
          </li>
          <li>
            상품 정보, 품질, 배송, 교환과 환불의 책임은 그 기업에 있습니다. 다만
            법에서 중개자의 책임으로 정한 것과 운영팀의 잘못으로 생긴 일은
            운영팀이 책임집니다.
          </li>
        </ol>
      </Section>
      <Section title="제5조 주문과 결제">
        <ol>
          <li>주문한 뒤 10분 안에 결제하지 않으면 주문이 취소됩니다.</li>
          <li>결제가 승인되면 거래가 이루어집니다.</li>
        </ol>
      </Section>
      <Section title="제6조 취소와 환불">
        <ol>
          <li>
            상품을 보내기 전에는 '내 주문'에서 전부 또는 일부를 취소할 수
            있습니다. 취소한 금액은 결제한 방법으로 돌려줍니다.
          </li>
          <li>
            이 약관은 전자상거래법 등이 소비자에게 보장하는 청약철회 권리를
            제한하지 않습니다.
          </li>
        </ol>
      </Section>
      <Section title="제7조 하면 안 되는 일">
        <ol>
          <li>욕설, 혐오, 도배로 다른 사람을 불편하게 하는 일</li>
          <li>다른 사람의 개인정보를 채팅에 적는 일</li>
          <li>서비스를 일부러 멈추게 하거나 다른 사람의 계정에 들어가는 일</li>
          <li>법을 어기는 상품을 팔거나 방송하는 일</li>
        </ol>
        <p>이런 일이 있으면 운영팀이 채팅을 막거나 방송을 끝낼 수 있습니다.</p>
      </Section>
      <Section title="제8조 회원이 쓴 글">
        <ol>
          <li>채팅에 쓴 글의 권리는 쓴 사람에게 있습니다.</li>
          <li>
            운영팀은 방송 화면과 방송 리포트에 보여 주는 데에만 그 글을 씁니다.
          </li>
          <li>
            탈퇴해도 글은 남고 이름은 '탈퇴한 회원'으로 보입니다. 지우고 싶은
            글이 있으면 운영팀에 요청할 수 있습니다.
          </li>
        </ol>
      </Section>
      <Section title="제9조 탈퇴">
        <ol>
          <li>
            '내 정보'에서 언제든 탈퇴할 수 있습니다. 결제 중이거나 환불이 끝나지
            않았으면 끝난 뒤에 할 수 있습니다.
          </li>
          <li>
            탈퇴한 뒤 지우는 정보와 남는 정보는{" "}
            <Link to="/privacy" className={LINK}>
              개인정보 처리방침
            </Link>
            에 있습니다.
          </li>
        </ol>
      </Section>
      <Section title="제10조 서비스의 변경과 중단">
        <ol>
          <li>
            점검이나 장애로 서비스를 잠시 멈출 수 있습니다. 미리 알 수 있는
            일이면 먼저 알립니다.
          </li>
          <li>서비스를 끝낼 때는 30일 전에 알립니다.</li>
        </ol>
      </Section>
      <Section title="제11조 분쟁">
        <p>
          이 약관은 대한민국 법을 따릅니다. 분쟁이 생기면 법에서 정한 법원에서
          해결합니다.
        </p>
      </Section>
    </Document>
  );
}

export function PrivacyPage() {
  return (
    <Document title="개인정보 처리방침" version={PRIVACY_VERSION}>
      <p>{OPERATOR}(이하 '운영팀')는 회원의 개인정보를 아래처럼 다룹니다.</p>
      <Section title="1. 무엇을 왜 받고 언제까지 가지고 있나요">
        <Table
          head={["무엇", "왜", "언제까지"]}
          rows={[
            [
              "이메일, 비밀번호(되돌릴 수 없게 바꿔 저장), 닉네임",
              "가입, 로그인, 채팅에 이름 보이기",
              "탈퇴할 때까지",
            ],
            [
              "관심사, 출생연도, 성별 (선택)",
              "회원별 맞춤 상품 추천",
              "동의를 철회하거나 탈퇴할 때까지",
            ],
            [
              "가입 없이 써 보는 임시 계정: 자동으로 정한 닉네임",
              "채팅에 이름 보이기, 주문",
              "만든 때부터 24시간. 결제나 환불이 끝나지 않았으면 끝난 뒤에 지움",
            ],
            [
              "약관에 동의한 시각과 버전(임시 계정 포함)",
              "동의한 사실 확인",
              "탈퇴하거나 임시 계정이 지워진 뒤 5년",
            ],
            [
              "장바구니, 알림",
              "담아 둔 상품과 소식 보여 주기",
              "탈퇴할 때까지",
            ],
            [
              "배송지: 받는 사람 이름, 전화번호, 우편번호, 주소",
              "주문할 때 받는 곳 적기. 상품은 실제로 배송되지 않습니다",
              "지우거나 탈퇴할 때까지",
            ],
            [
              "주문에 옮겨 적은 받는 곳",
              "어디로 보내기로 한 주문인지 남기기",
              "탈퇴할 때까지. 결제하지 않고 끝난 주문의 것은 바로 지움",
            ],
            [
              "주문, 결제, 취소, 환불 기록",
              "주문 처리와 거래 기록 보존",
              "5년",
            ],
            [
              "채팅 글, 좋아요, 방송에 들어온 기록",
              "방송 진행과 방송 리포트",
              "1개월",
            ],
            [
              "브라우저마다 만든 시청 번호, 시청 시각",
              "방송 리포트의 사람 수 세기",
              "1개월",
            ],
            [
              "로그인 시도: IP 주소와 적은 이메일을 합쳐 바꾼 값",
              "로그인을 여러 번 틀리는 것 막기",
              "마지막 시도 뒤 5분. 로그인에 성공하면 바로 지움",
            ],
            [
              "가입 시도: IP 주소를 바꾼 값",
              "가입을 지나치게 여러 번 하는 것 막기",
              "처음 가입한 때부터 10분",
            ],
            [
              "임시 계정 시작 시도: IP 주소를 바꾼 값",
              "임시 계정을 지나치게 여러 번 만드는 것 막기",
              "처음 시작한 때부터 10분",
            ],
            [
              "비밀번호 확인 시도: 회원 번호를 바꾼 값",
              "비밀번호 바꾸기와 탈퇴에서 여러 번 틀리는 것 막기",
              "마지막 시도 뒤 5분. 맞으면 바로 지움",
            ],
            [
              "웹 서버 접속 기록: IP 주소, 시각, 연 주소, 브라우저 종류, 앞서 보던 주소",
              "장애와 공격 살펴보기",
              "날수를 정해 두지 않음. 기록이 정해 둔 크기를 넘으면 오래된 것부터 지움",
            ],
            [
              "검색에 적은 문장, 검색 결과, 고른 방송 (누가 검색했는지는 적지 않음)",
              "찾기 개선",
              "기간을 아직 정하지 않음",
            ],
            [
              "도배를 막기 위한 기록: 회원 번호, 최근 글을 알아볼 수 없게 바꾼 값, 경고 횟수",
              "채팅 도배 막기",
              "최근 글은 30초, 경고는 5분, 채팅 금지는 1일",
            ],
            [
              "채팅에서 말이 막힌 기록: 회원 번호와 시각",
              "방송 운영과 방송 리포트",
              "기간을 아직 정하지 않음",
            ],
            [
              "방송하는 사람의 영상과 목소리",
              "방송과 다시보기",
              "녹화는 7일. 개인정보를 가린 자막과 주제도 7일",
            ],
          ]}
        />
        <p>기업, 쇼호스트, 운영자에게서는 아래도 저장합니다.</p>
        <Table
          head={["무엇", "왜", "언제까지"]}
          rows={[
            [
              "올린 상품과 검수 신청, 검수 결과와 사유, 검토한 운영자, 가격과 재고를 바꾼 사람과 때",
              "상품 판매와 검수",
              "기간을 아직 정하지 않음",
            ],
            [
              "모집 글, 지원할 때 적은 한마디, 방송 뒤 별점과 한마디",
              "기업과 쇼호스트 잇기",
              "기간을 아직 정하지 않음",
            ],
            [
              "방송 중 감지한 욕설 단어와 시각, 방송을 끝낸 운영자와 메모, 운영자가 자막을 조회한 기록",
              "방송 운영과 분쟁 확인",
              "기간을 아직 정하지 않음",
            ],
          ]}
        />
        <p>
          기업, 쇼호스트, 운영자 계정과 미리 만든 계정은 화면에서 탈퇴할 수
          없습니다. 지우려면 아래 연락처로 요청해 주세요.
        </p>
        <p>
          카드 번호는 토스페이먼츠의 결제창에 적으며 {OPERATOR}는 받거나
          저장하지 않습니다.
        </p>
      </Section>
      <Section title="2. 탈퇴하면 어떻게 되나요">
        <ul>
          <li>
            임시 계정은 만든 때부터 24시간이 지나면 탈퇴한 것과 똑같이 지웁니다.
            결제나 환불이 끝나지 않았으면 끝난 뒤에 지웁니다.
          </li>
          <li>
            이메일, 닉네임, 비밀번호, 장바구니, 알림, 선택 정보, 배송지, 주문에
            옮겨 적은 받는 곳은 바로 지웁니다.
          </li>
          <li>
            주문, 결제, 취소, 환불 기록은 전자상거래법 시행령 제6조의 보존
            기간에 맞춰 5년 동안 보관합니다. 이메일과 닉네임은 떼고 회원 번호만
            남깁니다.
          </li>
          <li>
            채팅 글은 '탈퇴한 회원'이라는 이름으로 남습니다. 지우고 싶은 글이
            있으면 아래 연락처로 요청할 수 있습니다.
          </li>
        </ul>
      </Section>
      <Section title="3. 어떻게 지우나요">
        <p>데이터베이스에서 지웁니다.</p>
      </Section>
      <Section title="4. 다른 곳에 주나요">
        <ul>
          <li>회원의 이메일을 상품을 파는 기업에 주지 않습니다.</li>
          <li>법에 따라 수사기관 등이 요구할 때만 예외로 합니다.</li>
        </ul>
      </Section>
      <Section title="5. 일을 맡기는 곳">
        <Table
          head={["맡기는 곳", "하는 일", "보내는 것"]}
          rows={[
            [
              "Amazon Web Services (서울 리전)",
              "서버, 데이터베이스, 사진과 녹화 보관, 방송 영상 전송",
              "위 1번의 정보",
            ],
            [
              "토스페이먼츠",
              "테스트 결제와 환불",
              "주문 번호, 상품 이름, 금액",
            ],
            [
              "카카오 우편번호 서비스. '주소 찾기'를 열 때만",
              "주소 찾기",
              "주소 찾기에 적은 말, IP 주소와 브라우저 정보",
            ],
            [
              "Amazon Transcribe (서울 리전). 이 기능을 켠 방송에서만",
              "방송하는 사람의 말을 글자로 바꾸기",
              "방송하는 사람의 목소리",
            ],
            [
              "Ollama. 이 기능을 켠 방송에서만",
              "방송의 주제 나누기",
              "개인정보를 가린 자막, 상품 이름",
            ],
          ]}
        />
        <p>
          Ollama는 우리가 쓰는 AWS 계정 밖에서 운영되는 서비스입니다. 이 기능을
          켠 방송에서는 위의 내용이 나라 밖에서 처리될 수 있습니다. 상품
          검수(Amazon Nova)는 상품 이름, 설명, 사진만 보내고 회원 정보는 보내지
          않습니다.
        </p>
      </Section>
      <Section title="6. 쿠키와 브라우저에 저장하는 것">
        <Table
          head={["무엇", "왜"]}
          rows={[
            [
              "로그인 쿠키",
              "로그인 유지. 마지막으로 쓴 뒤 12시간(임시 계정은 24시간)이 지나면 풀립니다",
            ],
            ["XSRF-TOKEN 쿠키", "다른 사이트가 회원인 척 요청하는 것 막기"],
            ["방송마다 만든 시청 번호", "같은 사람을 두 번 세지 않기"],
            [
              "채팅 모양, 마이크 선택, 보내던 주문",
              "화면을 다시 열어도 이어 쓰기",
            ],
          ]}
        />
        <p>
          브라우저 설정에서 막거나 지울 수 있습니다. 쿠키를 막으면 로그인할 수
          없습니다. 광고나 분석을 위한 외부 쿠키는 쓰지 않습니다.
        </p>
      </Section>
      <Section title="7. 회원의 권리">
        <ul>
          <li>
            '내 정보'에서 닉네임, 비밀번호, 선택 정보를 바꾸고, 선택 정보의
            동의를 철회하고, 탈퇴할 수 있습니다.
          </li>
          <li>
            화면에서 할 수 없는 열람, 정정, 삭제, 처리 정지는 아래 연락처로
            요청할 수 있습니다.
          </li>
          <li>만 14세 미만은 가입을 받지 않습니다.</li>
        </ul>
      </Section>
      <Section title="8. 안전하게 지키기 위해 하는 일">
        <ul>
          <li>비밀번호는 되돌릴 수 없게 바꿔 저장합니다.</li>
          <li>화면과 서버 사이는 HTTPS로 암호화합니다.</li>
          <li>역할마다 볼 수 있는 것을 나눕니다.</li>
        </ul>
      </Section>
      <Section title="9. 개인정보 보호 담당">
        <p>
          {PRIVACY_OFFICER} · {CONTACT}
        </p>
      </Section>
      <Section title="10. 도움을 받을 수 있는 곳">
        <ul>
          <li>개인정보침해신고센터: 국번 없이 118, privacy.kisa.or.kr</li>
          <li>개인정보분쟁조정위원회: 1833-6972, www.kopico.go.kr</li>
        </ul>
      </Section>
      <Section title="11. 바뀌면 알립니다">
        <p>처리방침을 바꾸면 시행하기 7일 전부터 서비스 화면에 알립니다.</p>
      </Section>
    </Document>
  );
}

function Document({
  title,
  version,
  children,
}: {
  title: string;
  version: string;
  children: ReactNode;
}) {
  return (
    <article className="mx-auto max-w-2xl text-body-15 break-keep wrap-anywhere [&_li]:mt-1 [&_ol]:list-decimal [&_ol]:pl-5 [&_p]:mt-2 [&_ul]:list-disc [&_ul]:pl-5">
      <PageTitle>{title}</PageTitle>
      <p className="text-gray-500">
        버전 {version} · 시행일 {koreanDay(version)}
      </p>
      <div className="grid grid-cols-1 gap-8 pt-6">{children}</div>
    </article>
  );
}

function Section({ title, children }: { title: string; children: ReactNode }) {
  return (
    <section>
      <h2 className="mb-2 text-heading-20 font-bold">{title}</h2>
      {children}
    </section>
  );
}

function Table({ head, rows }: { head: string[]; rows: string[][] }) {
  return (
    // 좁은 화면에서는 칸 안에서 줄을 바꾼다. 긴 주소처럼 넘치는 것이 있으면 표만 옆으로 민다.
    <div className="overflow-x-auto">
      <table className="w-full border-collapse text-left text-body-14">
        <thead>
          <tr>
            {head.map((name) => (
              <th key={name} className="border border-gray-200 bg-gray-50 p-2">
                {name}
              </th>
            ))}
          </tr>
        </thead>
        <tbody>
          {rows.map((row) => (
            <tr key={row[0]}>
              {row.map((cell, index) => (
                <td
                  key={head[index]}
                  className="border border-gray-200 p-2 align-top"
                >
                  {cell}
                </td>
              ))}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}
