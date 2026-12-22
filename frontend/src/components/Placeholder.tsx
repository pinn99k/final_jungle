export function Placeholder({ title }: { title: string }) {
  return (
    <section className="flex flex-col gap-2 p-8">
      <h1 className="text-2xl font-bold">{title}</h1>
      <p className="text-sm text-gray-500">아직 만들지 않은 화면이에요.</p>
    </section>
  );
}
