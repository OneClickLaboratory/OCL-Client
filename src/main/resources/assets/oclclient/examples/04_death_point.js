// Пример 4. Запоминает место смерти, команда /ocl death показывает его,
// а клавиша из настроек выводит подсказку с расстоянием до него.
module({
  name: "Точка смерти",
  description: "Запоминает, где ты умер, и показывает расстояние до этого места",
  settings: {
    key:  { type: "key",  label: "Клавиша: расстояние до точки", default: "O" },
    show: { type: "bool", label: "Показывать на HUD", default: true }
  }
});

let death = storage.get("death", null);
let lastPos = null;

function dist(p, d) {
  return Math.round(Math.hypot(p.x - d.x, p.y - d.y, p.z - d.z));
}

on("tick", () => {
  const p = me();
  if (p && p.health > 0) lastPos = { x: p.x, y: p.y, z: p.z, dim: p.dimension };
});

on("death", () => {
  if (!lastPos) return;
  death = lastPos;
  storage.set("death", death);
  print(`§cТы умер на §f${Math.round(death.x)} ${Math.round(death.y)} ${Math.round(death.z)}`);
});

on("key", () => {
  const p = me();
  if (!death || !p) return toast("Точка смерти ещё не записана");
  toast(`До точки смерти: ${dist(p, death)} блоков`);
});

on("hud", g => {
  const p = me();
  if (!settings.show || !death || !p) return;
  const t = `☠ ${dist(p, death)} м`;
  g.text(t, g.w / 2 - g.width(t) / 2, 6, "#ff8080");
});

command("death", () => {
  if (!death) return print("Точка смерти не записана");
  print(`Последняя смерть: ${Math.round(death.x)} ${Math.round(death.y)} ${Math.round(death.z)} (${death.dim})`);
}, "показать координаты последней смерти");
