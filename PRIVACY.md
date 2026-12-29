# Privacy policy

Soul Launcher has no telemetry and no ads. Settings, accounts and logs are stored on your computer. The Microsoft refresh token is kept in the system credential store. So is the Minecraft access token, until it runs out after about a day.

The launcher does connect to online services. Each one receives your IP address and the data needed for the request.

| Service | When | What is sent |
| --- | --- | --- |
| OpenLauncher sign-in service (openlauncher.api.codevbox.com) | Microsoft sign-in and sign-in renewal | The sign-in code, and your Microsoft refresh token on renewal. This service is run by a third party, not by Soul Launcher. |
| Microsoft and Mojang (including minecraftservices.com) | Sign-in, game downloads, skins and capes | Sign-in data, and any skin you upload |
| Epic Online Services | Only while Soul Online is on (it is off until you turn it on) | A public card: your Minecraft name and UUID, the cosmetics you wear, whether you are in the launcher or in a game, and a signature that proves the account is yours (from Mojang, or made with your offline password). Friend requests name the other player in a scrambled form. Server addresses are sent only when you invite a friend, encrypted for that friend. |
| Epic Online Services, to friends only | While Soul Online is on, unless "Show friends what I play" is off | How long you are online and played today, the server, game, map and scores shown on your scoreboard, and your last games. Sent straight to friends who are online, encrypted by Epic, through its relay, so friends don't learn your IP address. |
| Epic Online Services, to one friend | When you send a gift or share a Space | The gift (which item), or the Space's name, version, loader and list of mods. No files and no worlds. Same encrypted way as above. |
| Mojang (sessionserver.mojang.com, textures.minecraft.net) | Opening the page of a friend with a Microsoft account | That friend's UUID, to load their skin |
| mc-heads.net | Showing player heads | The Minecraft username of the player shown |
| GitHub | Update checks, server list, Soul Client files, hosted pages | Standard web requests |
| Modrinth and CurseForge | Searching, installing and updating mods | Search terms, game version, loader and mod identifiers |
| Fabric, Quilt, Forge, NeoForge, Legacy Fabric, Ornithe and OptiFine download hosts (including bmclapi2.bangbang93.com) | Installing loaders | Standard download requests |

Soul Online, what others see of you and friend requests can be turned off in Settings > Online. Your friend list, play time, Soul Coins, gifts and what friends last shared with you are stored on your computer. So are the skins you wear, so that they show without internet and you can change back to an old one; skins saved by the official Minecraft Launcher on the same computer are read too, never changed or sent. An offline password is never saved or sent; the key made from it is kept in the system credential store.

Automatic mod updates can be turned off in Settings > Performance. You can use an offline account to avoid Microsoft sign-in.

Questions: https://github.com/unmid/SoulLauncher/issues
