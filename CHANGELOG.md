# Changes

What is new and what changed in each version. Each section is also the text of that version's
[release](https://github.com/MinecraftBuddy/minecraft-buddy/releases).

## 0.5.31

- Obtain items comes home more often, and sets off a server's anti-cheat far less: the head turns and
  the hand digs at a player's pace, also when the game runs at few frames a second.
- The way home works from a mine under the base, and up to a base high above the ground: the buddy goes up beside the base and
  fetches the blocks for it first.
- What an order put down on the way out is taken back: the blocks in the base, the crafting table and the furnace.
- The pack fits the order better: the order's own tool, what its recipe needs (iron for chains), and a Silk Touch tool last.
- New things that come home: salmon and cod, stripped logs and stems, bamboo hanging signs. Nether wart is looked for in a fortress.
- An order for an animal that is nowhere to be found ends after 45 minutes, with the reason.
- Witches are fought, not waited out. A creeper about to blow up is never ignored.
- A new order stops what the buddy was doing at a chest or a furnace. Before, the order could be reported done without the
  goods in the chest.
- When a bed in the base cannot be reached at night, the buddy tries another one. In a large base the buddy goes to bed from
  anywhere inside it, and no longer spends the night in a hole.

## 0.5.30

- **Obtain items**: the buddy fetches what you order and brings it home. Name an item and a count in the panel (the mode
  **Obtain items**), in Telegram (`!obtain 4 diamond blocks`) or, for a trusted player with whisper commands on, by
  whisper in the game, also inside a sentence ("can you obtain 4 diamond blocks please?"). The buddy first says how often
  such an order came home in practice and what to know about this one, and goes only after a yes: **Start** in the
  panel, `!obtain yes` in Telegram, "yes" by whisper. The docs' page Obtain items has the detail.
- An order starts at the buddy's base: armour, tools and food come from its chests, and the goods go into them. Away from
  the base the buddy goes home first. AFK mode goes off for the order and comes back when it ends.
- **Away from the base an order takes what it needs where it stands, also out of a build.** Within 64 blocks of the
  base's bed only ground is dug. Every order says so before the yes: order only where that is fine. The docs name the
  other limits, such as a base the buddy cannot walk back to and a server's anti-cheat.
- Costly things can stay at home. Switches in the panel under Obtain items (the elytra, diamond and netherite armour and
  tools, enchanted gear, a totem, potions, shulker boxes), or `obtain exclude elytra` by whisper and
  `!obtain exclude elytra` in Telegram. What is switched off stays in the base's chests, and the next best is taken.
- Places: the buddy remembers the biomes and the structures it sees (a village, a nether fortress, a spawner, portals and
  more), on every server. An order for something of a far biome heads straight for a place the buddy knows: going there
  together once is enough. The panel lists them under **Places**.
- The image now holds the autopilot that plays an order, with its licences: an update brings it along. With it the game
  uses about 0.4 GB more memory.

## 0.5.29

- Chat keeps working in a game that runs for days. After two days the server refused everything the buddy said ("Chat
  disabled due to expired profile public key"), and joining again did not help. The game now starts anew by itself
  before then, at a quiet moment: about a minute off the server, once every two days.
- Telegram: what the server answers to a line you typed, such as a refusal or a command's reply, always comes in, also
  with server lines off.

## 0.5.28

- The buddy joins again after a server restart, also when the server's machine cannot be reached for a while. Before,
  one such attempt could leave the game waiting for good, and Join did nothing then.

## 0.5.27

- After an update the panel says that this is why the view is grey: "Updated to 0.5.27: … is back in a minute or two",
  from the moment the page is back until the buddy is in the game again. The same after a restart of the container.
- Telegram: the game's chat is no longer lost when Telegram cannot be reached for a few minutes. It comes in once
  Telegram is back, under a line that says how long it was gone.

## 0.5.26

- Take control: a buddy that crouched along with you (**Crouch**) no longer stays crouched, at a sneak's pace, while
  you play. Only your keys count, and the buddy crouches again when you stop.
- While the buddy is not in the game, the map, the 3D view and the chat say why and turn grey: off the server, the game
  starting or stopped, or no connection to the panel (as during an update). A chat line typed then is not sent and
  stays in the box, and Take control waits until the buddy is back.
- The chat shows the buddy's own coming and going in yellow: the game started, joined, left, or off the server after a
  kick or a lost connection, with what the server said.
- A buddy that leaves the server shows as offline in the panel within a few seconds, not up to ten.

## 0.5.25

- Settings, Status shows the version on one line: an update link when a newer one is out, and the release notes.

## 0.5.24

- Scrolling up in the panel's chat now loads 200 older messages at a time, also when the buddy's activity filled the
  hours between them. Chat and Activity each scroll back on their own.

## 0.5.23

- An Update now always brings the newest mod along. A buddy set up with jars of its own (`BUDDY_JARS: folder`) keeps
  them only while they are not older than the update's.

## 0.5.22

- The panel's colours now stay apart with red/green colour blindness: online, running and done are blue instead of
  green, a warning in the Telegram settings is yellow, and on the map a chest is yellow and a field cyan.

## 0.5.21

- **Walk there** while the buddy sits: the buddy rides on as long as that gets closer, then walks the rest. A boat goes
  over the water to the shore; a horse, a pig with its stick or a happy ghast is steered there; a minecart follows its
  rails. From a cushion or a bed the buddy gets up first.

## 0.5.20

- Browsers and password managers now fill in only the panel's password, no other field.
- When someone who is not in Trusted players writes to the bot in Telegram, the panel's chat says so, with that
  person's Telegram user id. If the bot does not answer you, check your own id there: a password manager may have
  put a login name in it.
- On a computer the chat stays in view while you scroll the page, so typing in it no longer makes the page jump,
  also with a tall menu open.

## 0.5.19

- When the buddy dies, Take control shows the coordinates where the buddy's things are.
- **Deaths and advancements in Telegram**, each with a switch of their own. The game's own lines are known on any server;
  where a plugin writes its own, the server profile's new texts death and advancement match them.
- When the buddy dies, Telegram says where.
- After a kick or a lost connection, Telegram says so with the server's reason, and when the buddy joins again.

## 0.5.18

- **Chat from outside the game in Telegram.** A server profile can now say how lines the server passes on from IRC or
  Discord look (Lines the server sends: `relay`). Those lines then come into Telegram with players' chat, as the server
  shows them, also when other server messages are off.

## 0.5.17

- In Take control, new chat lines now sit at the bottom left, level with the block name at the bottom right.

## 0.5.16

- **No more interruptions while watching.** In Take control the 3D view no longer greys out and rebuilds every few
  seconds. When the world is refreshed while you watch, it happens in place, without the loading bar.
- The 3D view's loading messages are worded more clearly.

## 0.5.15

- **A loading bar in the 3D view.** Take control and the 3D map show how far loading has got, from the click until
  the world is in view.
- **Coming back to the page** after a while (another tab or app in front, the computer asleep): the old 3D view is
  greyed out under the bar until it has caught up. The rest of the page reloads straight away.
- The 3D view opens faster: it builds the current world once, instead of an older copy first.
- When there is no world to show yet (the buddy is offline), the 3D view keeps trying on its own.

## 0.5.14

- **One Watchtower per buddy.** Updating from a panel now replaces only that buddy; the other buddies on the machine
  keep their version. A `compose.yaml` from before 0.5.14 needs one change:
  [Updates](https://github.com/MinecraftBuddy/minecraft-buddy/blob/master/docs/install.md#updates).

## 0.5.4

- **Plainer texts.** The panel, the Telegram bridge, the mod and the docs are shorter and say each thing once. The
  panel and the bridge call the buddy by name.
- **Sleep from** in a server profile is shown as a clock time (18:32) instead of ticks.
- **Leave and Join** explain what they do: Leave keeps the buddy offline until Join. After a kick or a lost
  connection, the buddy rejoins automatically within about half a minute.
- The mod's error messages say what failed instead of naming a file.

## 0.5.3

- **Inventory while watching.** Take control has an Inventory button while you watch (before Play, and in Around and
  Fly). It shows the inventory and armour in a card at the top right; click it again to close it. While playing, E
  inventory opens it as before.
- **Faster flying** in the 3D view: 20 blocks a second, 60 with Ctrl.
- The version has moved below the buttons in the header.

## 0.5.2

- **Version in the header.** The panel always shows the buddy's version. When a newer release is out, it turns
  copper with an arrow: click it to update (the panel asks first). Otherwise, clicking it opens Settings, Status.

## 0.5.1

- **New login after an update.** If Minecraft rejects the saved login after an update, the buddy gets a new one
  automatically, at most once an hour. Previously the buddy stayed offline until the login was reset by hand.
- If Minecraft asks the buddy to slow down when starting, the next attempt waits five minutes instead of twenty
  seconds.

## 0.5.0

- The first public release.
