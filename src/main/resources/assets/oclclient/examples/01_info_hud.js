// Пример 1. Свой HUD: здоровье, голод и скорость в углу экрана.
// Всё, что в settings, появится в меню модуля и сохранится само.
module({
  name: "Мой HUD",
  description: "Небольшая панель со здоровьем, голодом и скоростью",
  settings: {
    x:      { type: "number", label: "Позиция X", default: 6, min: 0, max: 400, step: 1 },
    y:      { type: "number", label: "Позиция Y", default: 40, min: 0, max: 300, step: 1 },
    speed:  { type: "bool",   label: "Показывать скорость", default: true },
    color:  { type: "color",  label: "Цвет текста", default: "#ffffff" }
  }
});

on("hud", g => {
  const p = me();
  if (!p) return;
  const lines = [
    `Здоровье: ${p.health.toFixed(1)} / ${p.maxHealth}`,
    `Голод: ${p.hunger}`
  ];
  if (settings.speed) lines.push(`Скорость: ${p.speed.toFixed(1)} бл/с`);

  const w = Math.max(...lines.map(l => g.width(l))) + 12;
  const h = lines.length * 11 + 8;
  g.round(settings.x, settings.y, w, h);
  g.bar(settings.x + 6, settings.y + h - 4, w - 12, 2, p.health / p.maxHealth, "#ff5555");
  lines.forEach((l, i) => g.text(l, settings.x + 6, settings.y + 5 + i * 11, settings.color));
});
