# Сборка Craft Assistant через GitHub Actions

В текущей среде ChatGPT нет исходящего сетевого доступа к Gradle/Maven-репозиториям. Java/JDK доступна, но Gradle и библиотеки Minecraft/Fabric невозможно загрузить отсюда. Этот workflow выполняет сборку на runner GitHub Actions, где зависимости загружаются из официальных репозиториев.

## Настройка

1. Создайте репозиторий на GitHub (можно Private).
2. Распакуйте этот архив и загрузите **содержимое папки проекта** в корень репозитория: `build.gradle`, `settings.gradle`, `gradle.properties`, `src/`, `build.bat` и папку `.github/`. Не помещайте проект в дополнительную вложенную папку.
3. Откройте вкладку **Actions**. Если GitHub попросит разрешить Actions, подтвердите.
4. Workflow `Build Craft Assistant` запустится после push. Его также можно запустить вручную через **Actions → Build Craft Assistant → Run workflow**.
5. Откройте завершённый запуск. Внизу страницы **Artifacts** скачайте `craft-assistant-mc1.20-jar`.
6. Распакуйте скачанный artifact. Устанавливаемый `.jar` поместите в `.minecraft/mods` вместе с Fabric API для Minecraft 1.20.

## Важно

- Workflow собирает проект на JDK 17 и Gradle 8.6.
- GitHub Actions — внешний сборочный сервер, а не доступ к компьютеру пользователя и не внутренний Gradle в ChatGPT.
- Успешный запуск workflow подтвердит компиляцию. Сам мод всё равно нужно проверить в Minecraft и на сервере.
- Если сборка упадёт, пришлите полный лог шага **Build mod** — тогда можно исправить уже конкретную ошибку сборки.
