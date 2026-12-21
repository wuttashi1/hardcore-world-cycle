package dev.hwc.platform.mc262;

import dev.hwc.HardcoreWorldCycle;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.UserWhiteListEntry;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.slf4j.LoggerFactory;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadLocalRandom;

/** Whitelist invitation only: never grants hardcore admission. */
public final class TotemInvitations {
    private TotemInvitations() {}
    private static final String[] MESSAGES = {
        "%s заглянул в глаза смерти и выторговал место для %s.",
        "%s потратил второй шанс, чтобы подарить %s первый.",
        "%s пережил невозможное. Свидетелем следующей главы станет %s.",
        "Разбитый тотем %s стал ключом в наш мир для %s.",
        "%s вернулся с того света не с пустыми руками — с приглашением для %s.",
        "Смерть уже вычеркнула имя %s. В ответ в летопись мира было вписано имя %s.",
        "%s стоял на краю бездны. Теперь у костра есть место для %s.",
        "Последний удар должен был закончить историю %s. Вместо этого началась история %s.",
        "%s услышал свой последний вздох — и превратил его в зов для %s.",
        "Тотем рассыпался в руках %s. Из его искр сложилось имя %s.",
        "%s оставил смерти сломанный тотем, а миру — имя %s.",
        "%s отказался стать последней строкой этой истории. Следующую напишет %s.",
        "Смерть протянула руку к %s, но получила приглашение на имя %s.",
        "%s нашёл выход из могилы и оставил дверь открытой для %s.",
        "За возвращение %s заплачено золотом тотема. В цену вошло место для %s.",
        "%s вырвал у судьбы ещё один рассвет. Встретить его сможет и %s.",
        "Когда сердце %s должно было замолчать, мир услышал имя %s.",
        "%s оказался крепче приговора. Врата этого мира открываются для %s.",
        "Там, где должна была стоять могила %s, теперь начинается дорога %s.",
        "%s поставил на кон жизнь. Выигрыш — место в нашем мире для %s.",
        "%s вернулся из темноты и принёс ещё один факел — для %s.",
        "Смерть потребовала имя %s. Тотем ответил именем %s — в списке живых.",
        "%s пережил свой финал. Для %s это только пролог.",
        "Осколки тотема %s упали на землю. Врата для %s поднялись из пепла.",
        "%s не отдал смерти ни шага. Зато уступил место у костра для %s.",
        "%s обменял последний оберег на ещё одну историю — историю %s.",
        "Мир приготовился проститься с %s. Вместо прощания он встречает %s.",
        "%s прошёл там, откуда не возвращаются. По оставленному следу придёт %s.",
        "%s сломал печать на собственном приговоре. Теперь путь открыт для %s.",
        "На границе жизни и смерти %s заключил сделку: ещё один вдох и место для %s.",
        "%s отстоял своё имя среди живых и добавил рядом имя %s.",
        "Тотем принял смерть вместо %s. Его последней волей стало приглашение для %s.",
        "%s превратил смертельный удар в стук по воротам. Ворота открылись для %s.",
        "У смерти были планы на %s. У судьбы — планы на %s.",
        "%s вернулся туда, где ещё горят костры. Один из них теперь ждёт %s.",
        "%s пережил ночь, которая должна была стать последней. На рассвете мы ждём %s.",
        "Смерть закрыла книгу на имени %s. Тотем открыл новую страницу для %s.",
        "%s заплатил тотемом за право продолжить путь. На этом пути появится %s.",
        "%s вынес из бездны единственную искру. Её хватило, чтобы осветить дорогу %s.",
        "Последняя защита %s обратилась в пепел. На пепле осталось имя %s.",
        "%s перехитрил смерть. Свободное место среди живых достаётся %s.",
        "%s заставил судьбу переписать концовку. В новой версии появляется %s.",
        "Тотем %s раскололся, но обещание осталось целым: здесь будет место для %s.",
        "%s не стал легендой о погибшем. Вместо этого начнётся легенда о %s.",
        "Сердце %s пропустило удар. Мир пропустил через свои врата %s.",
        "%s сорвал с себя тень могилы и бросил мост через бездну для %s.",
        "%s вернулся за продолжением. В следующей главе есть роль для %s.",
        "На весах судьбы жизнь %s перевесила смерть. Последняя золотая искра досталась %s.",
        "%s оставил свой последний шанс в осколках тотема. Среди них нашёлся первый шанс для %s.",
        "Смерть пришла за %s, но ушла ни с чем. А в наш мир скоро придёт %s."
    };
    public static void activated(ServerPlayer donor, ItemStack consumed) {
        var server = donor.level().getServer();
        var cycle = HardcoreWorldCycle.cycle();
        if (cycle == null || cycle.locked() || !consumed.is(Items.TOTEM_OF_UNDYING)
                || !server.getPlayerList().getWhiteList().isWhiteListed(donor.nameAndId())) return;
        var customName = consumed.get(DataComponents.CUSTOM_NAME);
        if (customName == null) return;
        String name = customName.getString();
        if (!name.matches("[A-Za-z0-9_]{3,16}")) {
            donor.sendSystemMessage(Component.literal("[HWC] Приглашение не создано: назовите тотем точным ником игрока (3–16 букв, цифр или _)."));
            return;
        }
        var inviter = donor.nameAndId();
        donor.sendSystemMessage(Component.literal("[HWC] Проверяем приглашение для " + name + "…"));
        // Profile lookup may use the network; never block the server tick.
        CompletableFuture.supplyAsync(() -> server.services().nameToIdCache().get(name))
            .whenComplete((profile, error) -> server.execute(() -> {
                if (!server.isRunning() || HardcoreWorldCycle.cycle() != cycle) return;
                var list = server.getPlayerList().getWhiteList();
                if (!list.isWhiteListed(inviter)) return;
                var online = server.getPlayerList().getPlayer(inviter.id());
                if (error != null || profile == null || profile.isEmpty()) {
                    if (online != null) online.sendSystemMessage(Component.literal("[HWC] Не удалось найти профиль " + name + ". Приглашение не создано."));
                    if (error != null) LoggerFactory.getLogger("hardcore-world-cycle").warn("[HWC] Invitation lookup failed for {}", name, error);
                    return;
                }
                var target = profile.get();
                if (list.isWhiteListed(target)) {
                    if (online != null) online.sendSystemMessage(Component.literal("[HWC] " + target.name() + " уже в whitelist. Допуск в хардкор не изменён."));
                    return;
                }
                list.add(new UserWhiteListEntry(target));
                try {
                    // Vanilla add logs save errors without throwing; explicitly verify persistence.
                    list.save();
                } catch (java.io.IOException failure) {
                    list.remove(target);
                    LoggerFactory.getLogger("hardcore-world-cycle").error("[HWC] Cannot save invitation for {}", target.name(), failure);
                    if (online != null) online.sendSystemMessage(Component.literal("[HWC] Ошибка сохранения whitelist. Сообщите администратору."));
                    return;
                }
                String message = MESSAGES[ThreadLocalRandom.current().nextInt(MESSAGES.length)].formatted(inviter.name(), target.name());
                server.getPlayerList().broadcastSystemMessage(Component.literal(message), false);
                HardcoreWorldCycle.discordNotice(true, "✨ Тотем открыл врата", dev.hwc.discord.DiscordCard.safe(message)
                        + "\n\n**" + dev.hwc.discord.DiscordCard.safe(target.name()) + "** добавлен в whitelist."
                        + "\n🛡 Новый участник входит защищённым гостем. Второй тотем откроет хардкор.", 0xf1c40f);
                LoggerFactory.getLogger("hardcore-world-cycle").info("[HWC] {} invited {} ({}) to whitelist; hardcore admission unchanged", inviter.name(), target.name(), target.id());
            }));
    }
}
