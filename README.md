# Каталог вузов

Консольное приложение: загружает список университетов по стране из
http://universities.hipolabs.com и сохраняет его в MongoDB. Поиск по названию
выполняется по уже сохранённым записям.

## Запуск

```bash
docker compose up -d
./gradlew run
```

Страна для примера: `Russian Federation`. Поиск: `Moscow`.
