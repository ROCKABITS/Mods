package pt.realmbarber;

import net.minecraft.network.chat.Component;

/** Emerald prices are item counts. Wallet prices are always stored in integer cents. */
public record HaircutPrice(boolean wallet, long amount) {
    long assistantShare() {
        return amount / 2;
    }

    public static HaircutPrice parse(boolean wallet, String input) {
        if (wallet) return new HaircutPrice(true, OriginsWallet.parse(input));
        if (!input.matches("[0-9]{1,2}")) throw new IllegalArgumentException();
        int count = Integer.parseInt(input);
        if (count > 64) throw new IllegalArgumentException();
        return new HaircutPrice(false, count);
    }

    public Component display() {
        if (wallet) return OriginsWallet.format(amount);
        return Component.translatable(
                amount == 1 ? "barber.one_emerald" : "barber.emerald_count", amount);
    }
}
