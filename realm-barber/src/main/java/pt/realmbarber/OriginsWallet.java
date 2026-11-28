package pt.realmbarber;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import pt.cronicasrp.ModAttachments;
import pt.cronicasrp.domain.Money;
import pt.cronicasrp.domain.Wallet;
import pt.cronicasrp.i18n.ModMessages;
import pt.cronicasrp.i18n.TranslationCatalog;
import pt.cronicasrp.network.ProfileNetwork;
import pt.cronicasrp.network.ProfilePackets;

/** Loaded only when the optional Realm Origins mod is available. */
final class OriginsWallet {
    private OriginsWallet() {}

    static long parse(String input) {
        return Money.parse(input);
    }

    static Component format(long cents) {
        return ModMessages.money(cents);
    }

    static boolean hasAccount(ServerPlayer player) {
        return player.getData(ModAttachments.PROFILE).created();
    }

    /**
     * Returns the native wallet error key on rejection. Both updated profiles are calculated by the
     * same operation Origins uses for /rp pay before either is installed.
     */
    static String pay(ServerPlayer client, ServerPlayer barber, long cents) {
        Wallet.Transfer transfer;
        try {
            transfer =
                    Wallet.transfer(
                            client.getData(ModAttachments.PROFILE),
                            barber.getData(ModAttachments.PROFILE),
                            cents);
        } catch (IllegalArgumentException failure) {
            return TranslationCatalog.ERRORS.getOrDefault(
                    failure.getMessage(), "error.cronicasrp.action_failed");
        }
        client.setData(ModAttachments.PROFILE, transfer.sender());
        barber.setData(ModAttachments.PROFILE, transfer.receiver());
        return "";
    }

    static void sync(ServerPlayer player) {
        ProfileNetwork.send(player, ProfilePackets.SYNC, "");
    }
}
