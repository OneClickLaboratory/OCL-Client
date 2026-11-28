// Пример 2. Предупреждение о низком здоровье со звуком и счётчиком в storage.
module({
  name: "Мало здоровья",
  description: "Крупное предупреждение, когда здоровье упало ниже порога",
  settings: {
    limit: { type: "number", label: "Порог (сердец)", default: 4, min: 1, max: 10, step: 0.5 },
    beep:  { type: "bool",   label: "Звук", default: true }
  }
});

let warned = false;

on("tick", () => {
  const p = me();
  if (!p) return;
  const low = p.health <= settings.limit * 2;
  if (low && !warned) {
    warned = true;
    alert("Мало здоровья!", "#ff4040");
    if (settings.beep) sound("block.note_block.bell", 0.6, 1);
    storage.set("warnings", storage.get("warnings", 0) + 1);
  }
  if (!low) warned = false;
});

command("lowhp", () => {
  print(`Предупреждений за всё время: ${storage.get("warnings", 0)}`);
}, "сколько раз сработало предупреждение");
