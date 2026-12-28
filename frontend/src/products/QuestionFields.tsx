import { useId } from "react";
import type { ProductForm, ProductQuestion } from "../api/products";
import { Field } from "../ui/Field";
import { INPUT } from "../ui/input";
import { type Answer, NOTHING, slotOf } from "./answers";

type Props = {
  form: ProductForm;
  /** COLOR에서 고를 색. */
  colors: string[];
  answers: Record<string, Answer>;
  onAnswer: (slot: string, answer: Answer) => void;
};

/** 고른 종류에 맞춰 서버가 준 질문을 칸으로 그린다. 종류마다 화면을 따로 만들지 않는다. */
export function QuestionFields({ form, ...rest }: Props) {
  return (
    <div className="grid gap-8">
      <Questions
        title="꼭 알려야 하는 정보"
        about={`${form.basis}가 알리라고 정한 정보예요. 모두 적어야 올릴 수 있어요.`}
        questions={form.notices}
        {...rest}
      />
      {form.features.length > 0 && (
        <Questions
          title="손님이 자주 묻는 것"
          about="비워도 돼요."
          questions={form.features}
          {...rest}
        />
      )}
    </div>
  );
}

function Questions({
  title,
  about,
  questions,
  colors,
  answers,
  onAnswer,
}: Omit<Props, "form"> & {
  title: string;
  about: string;
  questions: ProductQuestion[];
}) {
  const id = useId();
  return (
    <section aria-labelledby={id} className="grid gap-5 md:grid-cols-2">
      <div className="md:col-span-2">
        <h3 id={id} className="text-title-16 font-bold">
          {title}
        </h3>
        <p className="mt-1 text-body-14 text-gray-500">{about}</p>
      </div>
      {questions.map((question) => {
        const slot = slotOf(question);
        return (
          <Question
            key={slot}
            question={
              question.type === "COLOR"
                ? { ...question, options: colors }
                : question
            }
            answer={answers[slot] ?? { text: "" }}
            onAnswer={(answer) => onAnswer(slot, answer)}
          />
        );
      })}
    </section>
  );
}

type QuestionProps = {
  question: ProductQuestion;
  answer: Answer;
  onAnswer: (answer: Answer) => void;
};

function Question(props: QuestionProps) {
  const { label, type, required, none, hint } = props.question;
  const { answer, onAnswer } = props;
  const written = type === "TEXT" || type === "LONG_TEXT";
  const nothing = written && none !== null && answer.text === NOTHING;

  return (
    <div className={required || written ? "md:col-span-2" : ""}>
      {/* 적을 것이 없다고 고르면 새로 그려, 앞서 나온 "꼭 적어 주세요."를 지운다. */}
      <Field
        key={String(nothing)}
        label={label}
        optional={!required}
        hint={hint ?? undefined}
      >
        {type === "NUMBER" ? (
          <NumberInput {...props} />
        ) : written ? (
          <TextInput {...props} disabled={nothing} />
        ) : (
          <Choice {...props} />
        )}
      </Field>
      {written && none && (
        <label className="mt-1 flex min-h-11 w-fit items-center gap-2 text-body-14">
          <input
            type="checkbox"
            checked={nothing}
            onChange={() => onAnswer({ text: nothing ? "" : NOTHING })}
            className="size-5 accent-gray-900"
          />
          {none}
        </label>
      )}
    </div>
  );
}

/** Field가 이름, 도움말, 틀린 까닭을 잇는 값을 넣어 준다. 그대로 칸에 옮긴다. */
type ControlProps = QuestionProps & { disabled?: boolean };

function TextInput({
  question,
  answer,
  onAnswer,
  disabled,
  ...field
}: ControlProps) {
  const control = {
    ...field,
    disabled,
    name: question.key,
    required: question.required,
    value: disabled ? "" : answer.text,
    onChange: ({ target }: { target: { value: string } }) =>
      onAnswer({ text: target.value }),
  };
  return question.type === "TEXT" ? (
    <input
      maxLength={500}
      className={`${INPUT} disabled:bg-gray-100`}
      {...control}
    />
  ) : (
    <textarea
      rows={4}
      maxLength={2000}
      className={`${INPUT} py-3 disabled:bg-gray-100`}
      {...control}
    />
  );
}

function Choice({ question, answer, onAnswer, ...field }: ControlProps) {
  const { key, required, options, none } = question;
  return (
    <select
      name={key}
      required={required}
      value={answer.text}
      onChange={({ target }) => onAnswer({ text: target.value })}
      className={INPUT}
      {...field}
    >
      <option value="" disabled={required}>
        {required ? "골라 주세요" : "고르지 않을게요"}
      </option>
      {options.map((option) => (
        <option key={option}>{option}</option>
      ))}
      {none && <option value={NOTHING}>{none}</option>}
    </select>
  );
}

function NumberInput({ question, answer, onAnswer, ...field }: ControlProps) {
  const { key, label, required, units } = question;
  return (
    <div className="flex items-center gap-2">
      <input
        type="number"
        name={key}
        inputMode="decimal"
        step="any"
        min={0.1}
        max={1_000_000}
        required={required}
        value={answer.text}
        onChange={({ target }) => onAnswer({ ...answer, text: target.value })}
        className={INPUT}
        {...field}
      />
      {units.length === 1 ? (
        <span className="shrink-0 text-body-15">{units[0]}</span>
      ) : (
        <select
          aria-label={`${label} 단위`}
          value={answer.unit ?? units[0]}
          onChange={({ target }) => onAnswer({ ...answer, unit: target.value })}
          className={`${INPUT} max-w-24`}
        >
          {units.map((unit) => (
            <option key={unit}>{unit}</option>
          ))}
        </select>
      )}
    </div>
  );
}
