type Row = { optionId: number; stock: number; quantity: number };
export async function clearSoldOut<T extends { items: Row[] }>(
  shown: readonly Row[],
  latest: T,
  remove: (id: number) => Promise<T>,
) {
  let cart = latest;
  let count = 0;
  for (const row of shown) {
    if (row.stock !== 0) continue;
    const current = cart.items.find((item) => item.optionId === row.optionId);
    if (current?.stock !== 0 || current.quantity !== row.quantity) continue;
    cart = await remove(row.optionId);
    count++;
  }
  return { cart, count };
}
