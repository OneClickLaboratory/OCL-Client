// Пример 3. Автоответ в чате. Сообщения уходят не чаще 2 в секунду — это общий лимит песочницы.
module({
  name: "Автоответ",
  description: "Отвечает в чат, когда кто-то пишет ключевое слово",
  settings: {
    word:  { type: "text", label: "Слово-триггер", default: "!coords" },
    reply: { type: "text", label: "Ответ", default: "Я не раздаю координаты :)" },
    pause: { type: "number", label: "Пауза между ответами (сек)", default: 10, min: 2, max: 120, step: 1 }
  }
});

let last = 0;

on("chat", msg => {
  if (!settings.word || !msg.includes(settings.word)) return;
  if (Date.now() - last < settings.pause * 1000) return;
  last = Date.now();
  chat.send(settings.reply);
});
