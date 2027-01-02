import { allowsMotion } from "../ui/feedback";

export function cartFlight(imageUrl: string) {
  if (!imageUrl || !allowsMotion()) return;
  const target = document
    .querySelector<HTMLElement>("[data-cart-target]")
    ?.getBoundingClientRect();
  if (!target?.width || target.bottom <= 0 || target.top >= innerHeight) return;
  const src = new URL(imageUrl, location.href).href;
  const origin = Array.from(document.images)
    .find((img) => {
      if (img.src !== src) return false;
      const rect = img.getBoundingClientRect();
      return rect.width > 0 && rect.bottom > 0 && rect.top < innerHeight;
    })
    ?.getBoundingClientRect();
  if (!origin) return;
  const ghost = document.createElement("img");
  if (!ghost.animate) return;
  ghost.src = src;
  ghost.alt = "";
  ghost.className =
    "pointer-events-none fixed z-[70] size-12 rounded-xl bg-white object-cover shadow-float";
  const x = origin.left + origin.width / 2;
  const y = origin.top + origin.height / 2;
  ghost.style.left = x - 24 + "px";
  ghost.style.top = y - 24 + "px";
  document.body.append(ghost);
  const flight = ghost.animate(
    [
      { opacity: 0.9, transform: "translate(0,0) scale(1)" },
      {
        transform:
          "translate(" +
          (target.left + target.width / 2 - x) +
          "px," +
          (target.top + target.height / 2 - y) +
          "px) scale(.28)",
        opacity: 0.2,
      },
    ],
    { duration: 420, easing: "cubic-bezier(.4,0,.2,1)" },
  );
  flight.onfinish = flight.oncancel = () => ghost.remove();
}
