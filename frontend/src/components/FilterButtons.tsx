type Props<T extends string> = {
  label: string;
  options: readonly { value: T; label: string }[];
  value: T;
  onChange: (value: T) => void;
};

export function FilterButtons<T extends string>({
  label,
  options,
  value,
  onChange,
}: Props<T>) {
  return (
    <div role="group" aria-label={label} className="flex flex-wrap gap-2">
      {options.map((option) => (
        <button
          key={option.value}
          type="button"
          aria-pressed={option.value === value}
          onClick={() => onChange(option.value)}
          className={`min-h-11 border px-4 text-sm ${option.value === value ? "border-gray-900 font-bold" : "border-gray-200"}`}
        >
          {option.label}
        </button>
      ))}
    </div>
  );
}
