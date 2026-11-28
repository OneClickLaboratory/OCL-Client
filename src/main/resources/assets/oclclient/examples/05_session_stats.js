// Пример 5. Статистика сессии: время в игре, смерти и полученный урон. Таймеры, Map и storage.
module({
  name: "Статистика сессии",
  description: "Время в игре, число смертей и суммарный урон — с сохранением между запусками",
  settings: {
    hud: { type: "bool", label: "Показывать на HUD", default: true }
  }
});

let seconds = 0;
let damage = 0;
let deaths = storage.get("deaths", 0);

setInterval(() => { if (me()) seconds++; }, 1000);

on("damage", amount => { damage += amount; });
on("death", () => { deaths++; storage.set("deaths", deaths); });

function fmt(s) {
  const h = Math.floor(s / 3600), m = Math.floor(s % 3600 / 60);
  return `${String(h).padStart(2, "0")}:${String(m).padStart(2, "0")}:${String(s % 60).padStart(2, "0")}`;
}

on("hud", g => {
  if (!settings.hud) return;
  const rows = [`Время: ${fmt(seconds)}`, `Смертей: ${deaths}`, `Урон: ${Math.round(damage / 2)} ♥`];
  const w = Math.max(...rows.map(r => g.width(r))) + 12;
  g.round(g.w - w - 6, 6, w, rows.length * 11 + 6);
  rows.forEach((r, i) => g.text(r, g.w - w, 9 + i * 11));
});

command("stats", () => print(`За сессию: ${fmt(seconds)}, смертей всего: ${deaths}`), "статистика сессии");
