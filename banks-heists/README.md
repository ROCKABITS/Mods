# Banks & Heists

An English-language Minecraft 1.21.1 mod for NeoForge 21.1.256 and Java 21. Install the same build on clients and the server.

Realm Origins 0.5.7 is required for RP identities and wallet payments. Use Crown Ledger 0.2.7 for public funds, Contracts & Bounties 0.4.1 for the bounty board, and Laws & Justice 0.4.0 for prison handovers.

## Play

- **Personal Vault** — Place the block to create a vault. Open it to deposit, withdraw, rename, share and set slot priorities. Use the Bank Counter to browse your vaults. Item transfers take place at the physical vault. Left-click to move a stack and right-click to move one item. The owner has six priority points across all vaults.
- **Heists** — Interact with someone else's vault to start the alignment game. Use A and D to move and E to confirm. Select the loot, seal the bag and escape with it. The default personal vault boundary is 16 blocks from the block. An operator can adjust it with `/banksheists boundary <blocks>` while looking at the vault. No items are removed before extraction.
- **Personal bounties** — The first opening by the owner after a theft activates the bounty. Look for red slot markers or open the activity log. Higher theft severity reveals more precise clues. Wanted time runs for 15 minutes online per star and pauses in combat with hunters who accepted the bounty. Death keeps the case open. Five stars in the top-right HUD show the wanted level. Filled stars count toward your level, and the row disappears when the manhunt ends.
- **Contracts and custody** — Sneak-right-click a Contracts & Bounties board to open the heist bounty list. Accept the contract, use Bounty Handcuffs on the wanted player, then bring them to a Prison Intake Desk inside a configured Laws & Justice prison. Confirm the handover to use an available cell and return the loot. A bag stored elsewhere becomes a seized receipt. The reward goes to the hunter's Realm Origins wallet from uncommitted public funds.
- **Wanted posters** — Sneak-right-click a Contracts & Bounties board, select an active case and choose **Print wanted poster**. Use the sheet on a solid wall. It shows the suspect’s portrait, the current wanted stars and the maximum reward. Break it to move it. Every copy follows the same case. When a hunter delivers the suspect at a Prison Intake Desk, the poster gains a **CAPTURED** stamp signed with the hunter’s name. Cases that expire display **CASE CLOSED**.

  ![Two wanted posters on a wooden wall. The active case lists a reward and the captured case bears the hunter’s signature.](../media/banks-heists/0.1.1/wanted-posters.jpg)

- **Treasury** — Build a 3 × 3 × 3 cube. Center the Treasury Door on the front face and the Treasury Core on the back face. Fill the other 25 positions with Reinforced Walls. The current Crown Ledger manager can access the balance and move funds using their Realm Origins wallet. Sneak-right-click as manager to open the heist interaction. Treasury heists always trigger five stars and a server-wide alert.
- **Escrow** — A sealed bag represents server-held loot. It can be stored in a vault or Ender Chest. An intact bag opens for the thief after the wanted timer expires. If the bag has been destroyed, the reserved loot is returned when the case closes. A prison handover returns the loot at once. Returned items use the source slots when possible and the recovery list otherwise.

## Initial balance settings

The first build uses 12, 35, 80 and 160 weighted items as the cutoffs for two through five stars. A slot contributes the amount taken multiplied by one plus its priority points. Public heists reserve 20% of available Realm Origins funds, capped at €2,400. The Treasury extraction boundary is 24 blocks. The prison sentence lasts one online minute per initial star. Bounties pay up to €10 per initial star, limited by available public funds and wallet capacity.

## Build

In this directory run `./gradlew build` with Java 21. Gradle expects the companion JARs in the repository's `mod-pronto` directory. The JAR is written to `build/libs`. The English Figma design is the reference for the in-game panels, HUD and block art.
