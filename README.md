# llEgonia 1.3.0 — сборка через GitHub Actions

1. Создай новый репозиторий на GitHub (можно Private).
2. Распакуй этот архив и загрузи ВСЕ файлы (включая скрытую папку `.github/`) в корень репозитория.
3. Перейди во вкладку **Actions** → выбери запуск **Build llEgonia 1.3.0**.
4. Через ~30 секунд внизу страницы в разделе **Artifacts** скачай готовый **`llEgonia-1.3.0.jar`**.

Внутри одного JAR сохранены все старые легендарки (`bubble`, `calamity`, `brain`, `rage`, `water`) и добавлены три новые:
- `/ll give monochrome [игрок]` — Монохром (белый краситель)
- `/ll give thunder [игрок]` — Гром (медный меч)
- `/ll give pvepick [игрок]` — Пве кирка (неразрушимая медная кирка, Эфф 6, Удача 3)

Для звука *Tears Before Bedtime* положи `tears_before_bedtime.ogg` в ресурспак по пути `assets/monochrome/sounds/tears_before_bedtime.ogg` вместе с `resourcepack_template/assets/monochrome/sounds.json`.
