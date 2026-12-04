// Мост Java: скрипт работает с классами игры напрямую, как мод на Java.
// Нужно разрешение: после загрузки выполни  /ocl allow 06_java_bridge.js
// Имена классов, методов и полей такие же, как в исходниках мода (Yarn).
module({
  name: "Java: пример",
  description: "Показывает, как из скрипта вызывать классы игры",
  permissions: ["java"]
});

const BlockPos = Java.type("net.minecraft.util.math.BlockPos");
const ArrayList = Java.type("java.util.ArrayList");

// /ocl below — что за блок у тебя под ногами
command("below", () => {
  const p = Java.player();
  if (!p) return;
  const pos = new BlockPos(Math.floor(p.getX()), Math.floor(p.getY()) - 1, Math.floor(p.getZ()));
  const block = Java.world().getBlockState(pos).getBlock();
  console.log("Под ногами: " + block.getName().getString());
}, "название блока под ногами");

// /ocl hp — здоровье и сытость через объект игрока
command("hp", () => {
  const p = Java.player();
  if (!p) return;
  console.log("HP " + p.getHealth() + ", еда " + p.getHungerManager().getFoodLevel());
}, "здоровье и сытость");

// Функции скрипта можно передавать туда, где Java ждёт Runnable, Consumer, Comparator и т.д.
command("sorted", () => {
  const list = new ArrayList();
  [5, 1, 4, 2, 3].forEach(x => list.add(x));
  list.sort((a, b) => b - a);          // Comparator из функции
  console.log(Java.list(list).join(", "));
}, "пример: сортировка списка Java функцией");

// Клик по блоку: вернуть true — отменить действие (нужно разрешение java)
on("use_block", (pos, block) => {
  if (block === "minecraft:respawn_anchor") return true; // случайно не взорвать якорь
});

// Закрытые поля: obj.$get("имя") и obj.$set("имя", значение)
// Числа нужного типа: Java.int(5), Java.float(0.5), Java.double(1)
