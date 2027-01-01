/** 숫자만 적은 전화번호를 읽기 쉽게 나눈다. */
export function formatPhone(digits: string) {
  const head = digits.startsWith("02") ? 2 : 3;
  if (digits.length - head < 7) return digits;
  return `${digits.slice(0, head)}-${digits.slice(head, -4)}-${digits.slice(-4)}`;
}
