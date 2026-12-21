package dev.hwc.discord;

import java.net.URI;

/** Public connection details. No bot credentials. Reloaded automatically by the bridge. */
public record DiscordGuide(boolean enabled, String channelId, String modpackUrl, String serverAddress) {
    public DiscordGuide {
        if (channelId == null || (!channelId.isEmpty() && !channelId.matches("[0-9]{17,20}")))
            throw new IllegalArgumentException("Invalid guide channel");
        URI uri = URI.create(modpackUrl);
        if (!"https".equals(uri.getScheme()) || !"modrinth.com".equals(uri.getHost())
                || !uri.getPath().matches("/share/[A-Za-z0-9]+") || uri.getRawQuery() != null
                || uri.getFragment() != null || uri.getUserInfo() != null || uri.getPort() != -1)
            throw new IllegalArgumentException("Expected https://modrinth.com/share/CODE");
        if (serverAddress == null || !serverAddress.matches("[A-Za-z0-9.:-]{1,100}"))
            throw new IllegalArgumentException("Invalid server address");
    }
    public static DiscordGuide defaults() {
        return new DiscordGuide(false, "", "https://modrinth.com/share/EXAMPLE", "mc.example.org:25565");
    }
    public DiscordCard card() {
        return new DiscordCard("🔥 WUTSHY HC • У каждого мира есть последний рассвет", """
Я — хранитель хроники WUTSHY HC. Я считаю оставшиеся шансы, встречаю новых выживших и помню, когда один мир уступает место следующему.

**❤ Один мир. Общая судьба.**
Здесь жизни общие на весь мир. Каждая учитываемая смерть приближает финал. Когда запас исчерпан, начинается последняя сцена: мир сохраняется в резервную копию, а выжившие переходят в новый мир с новым seed. Новый цикл — новая глава; сброс прогресса определяется настройками сервера.

**✨ Первый тотем — приглашение**
Игрок из whitelist называет тотем твоим точным ником. Когда тотем спасает его от смертельного урона, твоё имя получает место в whitelist. Я объявлю об этом всему сообществу: кто-то заглянул в глаза смерти, чтобы открыть тебе дверь.

**🛡 Сначала — гость**
Ты входишь в режиме приключений, защищённым от урона. Пока ты гость, твоя смерть не расходует жизни мира. Это время познакомиться с людьми и решить, готов ли ты разделить их судьбу.

**🔥 Второй тотем — доверие**
Верифицированный хардкорщик в Survival берёт другой тотем и нажимает ПКМ по тебе. Тотем расходуется, тебе открывается Survival и допуск в хардкор. Просто подобрать брошенный тотем недостаточно. Теперь твоя жизнь связана с общим миром — согласно правилам учёта смертей.

**🎬 Последняя сцена**
Во время финальной катсцены нажми **F**, чтобы проголосовать за пропуск. Администратор может завершить её командой `/hwc skip`. После успешного сохранения и подготовки нового мира путешествие продолжается.

**💬 Два чата — одно сообщество**
Общайся здесь или в Minecraft: мост передаёт сообщения в обе стороны. Я публикую события тотемов, смертей и смены миров. Актуальные жизни и номер мира смотри в карточке состояния; описание канала обновляется с задержкой.

**⚔ Готов войти в историю?**
Minecraft **Java Edition 26.2**
Адрес: `%s`
📦 [Установить сборку через Modrinth](%s)

*Whitelist открывает дверь. Второй тотем означает, что тебе доверили судьбу мира.*
""".formatted(serverAddress, modpackUrl), 0xd4af37);
    }
}
