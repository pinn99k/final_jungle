import { Link } from "react-router";
import { FOCUS } from "../ui/parts";

const ROW =
  "flex min-h-11 cursor-pointer items-center gap-3 text-body-15 font-bold break-keep";
const BOX = `size-5 shrink-0 accent-brand-600 ${FOCUS}`;
// 새 창으로 열어야 가입 화면에 적던 것이 남는다.
const NEW_TAB = { target: "_blank", rel: "noopener" };

/** 가입하거나 임시 계정을 시작할 때 꼭 확인해야 하는 것. 처음에는 꺼 둔다. 개인정보 처리방침은 동의받는 글이 아니라 보여 주기만 한다. */
export function AgreementFields({
  terms,
  onTerms,
  over14,
  onOver14,
  collected = "이메일과 닉네임을",
}: {
  terms: boolean;
  onTerms: (agreed: boolean) => void;
  over14: boolean;
  onOver14: (checked: boolean) => void;
  /** 처리방침 안내에 적는 받는 것. 임시 계정은 이메일을 받지 않는다. */
  collected?: string;
}) {
  return (
    <div>
      <label className={ROW}>
        <input
          type="checkbox"
          name="terms"
          required
          checked={terms}
          onChange={({ target }) => onTerms(target.checked)}
          className={BOX}
        />
        <span>
          [필수]{" "}
          <Link to="/terms" {...NEW_TAB} className={`underline ${FOCUS}`}>
            이용약관
          </Link>
          에 동의해요
        </span>
      </label>
      <label className={ROW}>
        <input
          type="checkbox"
          name="over14"
          required
          checked={over14}
          onChange={({ target }) => onOver14(target.checked)}
          className={BOX}
        />
        [필수] 만 14세 이상이에요
      </label>
      <p className="mt-1 text-body-14 break-keep text-gray-500">
        {collected} 어떻게 쓰는지는{" "}
        <Link to="/privacy" {...NEW_TAB} className={`underline ${FOCUS}`}>
          개인정보 처리방침
        </Link>
        에서 볼 수 있어요.
      </p>
    </div>
  );
}
