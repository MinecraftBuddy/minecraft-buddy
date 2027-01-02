# Obtain items

A mode in which the buddy fetches an item and a count outside the base: whatever it takes, from the base's chests when
it is there, made or gathered otherwise, with every step in between (crafting, smelting, a better pickaxe first). The
design aims at the worst case: a bare start in a hardcore world, with nothing to take from, up to an elytra, without
dying on the way. Orders for everyday things (iron blocks, diamonds, obsidian, torches) take the same road, shorter.

## Ordering

An order from the panel, Telegram or a whisper is asked first: the buddy works it out and says how likely it is to come
home, with what to know about it (the notes), and starts only at a yes. Without an answer it drops after 5 minutes. One
order waits at a time; a new one replaces it. With AFK mode on, the yes takes the buddy out of AFK mode for the order
(the notes say so), and AFK mode goes back on when the order ends, however it ends, also after a restart in the middle;
AFK mode switched by hand meanwhile stays as set. The yes also ends a walk to a spot under way. With the mod off, or
on a server it does not play on, an order is not asked.

- **The panel**: the mode **Obtain items**. Search an item by its name (the list shows its picture and is what the
  buddy knows a way to from nothing, worked out from the game's own recipes and drops), type how many and who gets it,
  and **Fetch**. The order shows under the search with its estimate and notes: **Start** sends the buddy, **Cancel**
  drops it. Under it the progress: how many are gathered so far, the current step and for how long, or that the
  buddy is dug in for the night or to heal. **Stop** ends it; once it is over the panel says how it ended.
- **What the buddy does**, in a few words, on the line above the view while watching and under **Now** on the overview:
  the stage of the plan ("Going to the blaze spawner", "Bartering with piglins for fire resistance"), the detail under it
  ("a piglin admiring the gold") and what for ("9 blaze rods"); while something else takes over, that first and then
  what follows ("Fighting a wither skeleton; then killing blazes").
- **Watching an order** (**Take control**): at the left the plan (**Plan** shows and hides it): the order, its step, and
  the autopilot's tasks from the outer to the deepest (a golden helmet, its gold, the raw gold, the mine down to it). When
  something else takes over (monsters, food, lava, a fall, the buddy's own fighting), it shows on top as **Interrupted**
  and the plan under it waits. Under the plan a timeline of the order, newest on top: every step and task, every hit
  with the hearts before and after, every interruption and the return to the plan, a death. Hits show only here, not in
  the Activity tab.
- **Telegram**: `!obtain 4 diamond blocks` asks for four diamond blocks for you (a `please` at the end does no harm);
  the reply is the order, its estimate and the notes. `!obtain yes` sends the buddy, `!obtain no` drops it. The count goes first or last, the name as in the
  game (`!obtain diamond_block 4`) or in words (`!obtain iron block 9`), and `for Name` at the end brings them to
  another player. `!obtain` alone shows the order under way and the one that waits, `!obtain stop` ends both. A line
  comes when the order is done or given up.
- **By whisper in the game**: with `pmCommands` on (`buddy.json`, or `!set pmCommands on` in Telegram), a trusted
  player whispers the order without a `!`: `get 4 diamond blocks`, also `obtain` or `fetch`, with `for Alex` at the end
  for another player. The order may sit in a sentence: "can you help me obtain 4 diamond blocks please?" asks for the
  same, while "don't get...", "get" with no item after it ("get off") or a sentence with no item after the verb ("did
  you get home?") is no order. The buddy
  whispers back: "4 diamond blocks: about 9 in 10 such orders come home. Shall I go? Say yes or no.", with the notes;
  when they do not fit in that line, they come first in lines of their own and the question last. A line ends at the end of
  a sentence and fits the game's chat with the whisper command in front of it; nothing is left out. That
  player's answer that starts with yes or no ("yes please", "no thanks") answers it; another trusted player answers
  with `obtain yes` or `obtain no`. The asker then gets one whisper when the order starts, when it is done (where the
  goods are, below), when it is given up (why, where a player would know the reason) and when it ends in a death (where the
  things lie); also when the order lapses unanswered, is replaced by another one or is called off from the panel or
  Telegram, and when a costly piece could not be left at the base. A whisper needs a server profile for the server (any
  that fits its address): its `pm` text to hear one and its `msg` command to answer. Left out, they are the game's own
  whisper (`/msg`, "Steve whispers to you: ..."); a server whose plugin shows whispers otherwise (EssentialsX's
  "[Steve -> me] ...") sets both. A line in public chat is never an order, and the buddy never answers there.
- **The base comes with the order**: the base of whoever asks, else of whoever gets the goods, else the base the buddy
  keeps (a bed tapped in the game). Within 16 blocks of its bed and at most 8 blocks above or below it (its cellar, an
  upper floor, the roof), the order packs from the base as below. Farther away, far under or over the base, or in
  another dimension, the buddy goes home first: by the server's home command when that base is the only one, else on
  foot (out of the nether through a known portal), and the order begins within 6 blocks of the bed and on its level. A
  way home that gets no nearer the bed for 80 seconds is tried again. To a base high above the ground, the buddy climbs
  beside it, not straight up under the bed, and first gets the blocks the climb needs from the ground; that time does
  not count (the autopilot's `home_climb_blocks`, on by default). Never from its own pillar or a block it placed. Planks
  and logs in the bag count as blocks for the climb, the logs cut into planks first; the order's own are kept
  (`home_climb_wood`, on by default). To a base in the sea, the buddy leaves a deep mine by its own way down first, then
  crosses the water (`home_trail_first`, on by default). Out of a mine too: after 15 seconds under the base
  without getting nearer, the buddy comes up beside it (`home_under_base`, on by default). The climb keeps out from under
  the base up to the bed's height, also along a vine that ends right under the floor (`home_climb_under`, on by default). Deep in a cave and 200 blocks or
  more from the base, the buddy climbs to the open sky first and goes home from there, which is faster than through the
  caves (`home_surface_first`, on by default). After three tries, or four minutes without getting
  nearer, the order is given up before it starts: without the base's kit it could bring nothing home. The asker hears
  why ("I can't find a way up to the base, 65 blocks up, so I'm not fetching 4 oak buttons."), Telegram and the panel
  show the same end, and AFK mode comes back if the order had turned it off. With no base set, the notes say
  that nothing comes from chests, only what is in the bag, and that the figure counts on a stocked base.
- **The notes** say what will happen and what it means for the order: "First goes home to the base, 340 blocks away, to
  take armour, tools and food from its chests.", "The base's chests already hold 64 cobblestone." (as the buddy last
  saw them), "A yes stops the order under way (4 diamond blocks) and starts this
  one.", with `places_known` on the place the order heads for, and last the nearest structure the buddy knows that
  serves the order, said as knowledge only: "Knows a nether fortress 350 blocks from the portal." The distances of
  places and structures, here and in the panel's lists, are rounded to ten blocks under 300, to fifty under 1000, then
  to a hundred.
- **How likely it is**: before the order the buddy says how many in ten such orders came home with the goods in practice,
  with a range: "about 9 in 10 come home (80-90%, 292 tries)". An order tried fewer than ten times takes the figure of
  its kind (gathered, crafted, mob drops, nether, far biomes), else of all orders, and says what that means: "about 7 in
  10 such orders come home (a guess: this item was not practised enough)". Deaths are named when more than 1 in 20
  died. The Telegram reply and the whisper say it, and the panel shows it with the order. The figures come with the
  mod, from its practice runs from a stocked base, and change with each version.
- **The exchange file**: `{"cmd":"obtain","item":"diamond_block","count":4,"by":"Steve"}` fetches for Steve (without
  `by` the buddy keeps the items), `{"cmd":"obtain","stop":true}` stops, `{"cmd":"obtain"}` asks for the current
  order (an `obtain` event, `status`), and `"plan":true` only works the steps out (an `obtain` event, `plan`, with the
  steps). `"base":[x,y,z]` names the bed of a stocked base (see below). Such a command starts at once. Asked first:
  `"ask":true` holds the order (an `obtain` event, `asked`: `item`, `count`, `by`, `from`, `what` in words, the estimate
  as on `start`, `notes`, `expires_s`, `until`, `base`), `{"cmd":"obtain","confirm":true}` starts it,
  `"confirm":false` drops it (an `obtain` event, `dropped`, with `why`). `"say":"4 diamond blocks for Alex"` hands over
  a player's words (an order, `yes`, `no`, `stop`, or none for the status) and `"from":"Steve"` names who asks. The order
  that waits is `obtain.pending` in `state.json`, and in the `status` event.

**Far biomes**: an order for something that grows only in a far biome (acacia, cherry, jungle, mangrove, dark oak, pale
oak, poplar, spruce or birch wood, stripped or not, apples and oak saplings, cactus, lily pads, red sand, and with `fish_swim` cod, by the beach of a sea) is looked for on foot round
the base first, for about 12 game minutes. With an elytra and
rockets in the base's chests, the buddy then flies out in a line, lands by the block it sees and flies home with the goods;
nothing seen, it comes home and gives the order up with the reason (for spruce, birch, apples and oak saplings it lands and looks on from there on foot). With the switch
`line_far` (off) the buddy takes 320 rockets instead of 192 for wood, cactus and sand of the far biomes, and flies out up to 6,000 blocks
instead of about 3,700. Without an elytra and rockets it walks on (the switch
`fly_line`, on by default). The flight leaves in the morning, so that a whole line fits in the day. With `fly_rings_floor`
(minutes, off by default) it leaves on the first morning after that much looking on foot, without waiting for all 12
minutes. With `fly_second_line` (off by default), nothing seen on the first line sends the buddy home
for more rockets from the base's chests. The buddy waits in the open by the base (asleep in the bed at night) for a day
long enough for a whole line, then flies a second line at a right angle to the first, toward the side that showed more of the biome's kind of land.
Only when that line sees nothing too is the order given up, with both reasons.

**Animals**: with `animal_line` (on by default) an order that needs sheep, cows, pigs, chickens or rabbits (wool,
leather, feathers, meat) flies out the same way, after 5 minutes of looking when the land round the base has hardly any
place where that animal lives, else after 12. Nothing seen, the buddy lands and looks on from there on foot. Young animals are left alone: they drop nothing.

**Honeycomb**: with `nest_line` (on by default) an order that needs honeycomb (candles, beehives, waxed copper) flies
out by day when no bee nest that fills with honey is in view after three minutes: one with bees that can get out and a
flower near. The buddy lands by the nest, shears it and waits there for more honey. Honeycombs that fall into water are
fetched too.

**Copper**: cut copper, its stairs and slabs, chiseled copper and grates, waxed or not, are made at a stonecutter: four
waxed stairs take 9 copper ingots and one honeycomb there, 72 and four at a crafting table.

**Nether forests**: for something that grows only in a crimson or warped forest the buddy circles the portal for three
minutes, then walks one way out, with a turn after 900 blocks or where the way is shut. After a fight or a meal the buddy
goes on the same way (the switch `forest_line`, on).

**Ancient debris**: when none is in view the buddy digs for it: a stair down to y 15 in the nether, then a straight tunnel,
turning aside for lava. Debris counts only once it is laid bare. An iron pickaxe digs the tunnel while there is one; the
diamond one is kept for the debris (the switch `debris_tunnel`, on). Debris mined beside lava is not left behind: the
buddy puts a block into the lava under it, makes room in a full bag and, where no lava is near, steps up to it.

**Places**: going to a far biome together once is enough. Whatever it is doing, the buddy remembers the biome of the land
it sees, per server. An order for something of a far biome then skips the search (the switch `places_known` in the
autopilot's `tuning.properties`, on by default): it heads straight for the nearest place the buddy knows of a biome where
that grows, walked, or flown with an elytra and rockets from the base. A place given with the order wins. A place more
than about 3,700 blocks from the base is not used: the flight out, on the 192 rockets taken from the base, turns before
it, so the order searches as without one. The panel lists what the buddy knows under **Obtain items**, **Places**: each
far biome, how far from the base (from where the buddy stands when there is none), and what an order can fetch there.

**Structures**: the buddy also remembers the structures it sees, in every dimension, by blocks that hardly occur
elsewhere:

- a nether fortress: its nether brick fences and stairs, or a blaze spawner (not its bricks: a server's anti-xray sends
  fake ones inside the netherrack);
- a bastion remnant: many cracked polished blackstone bricks, or a magma cube spawner;
- a village: its bell; the crops of the fields round it say what it grows;
- a spawner, as one block, with the mob it spawns;
- a nether portal, where it is stepped into;
- a ruined portal: obsidian beside netherrack in the overworld, obsidian with no portal in it in the nether;
- a stronghold: an end portal frame, or a silverfish spawner;
- a desert pyramid (blue and orange terracotta with TNT), a jungle temple (mossy cobblestone with its trip wires or
  levers), an ocean monument (prismarine), a trial chamber (a trial spawner or a vault), an ancient city (reinforced
  deepslate) and an End city (purpur with end rods).

A structure is one entry however far it reaches. The land within about 64 blocks of the buddy is looked at again every two
minutes, so a portal a player builds or a spawner dug free beside the buddy is remembered, and one broken or mined is
forgotten; farther off, a chunk is looked at once in a game. No order heads for a remembered structure yet. An order that is asked gets a note of the nearest one that
serves it, and the panel lists them under **Places**: of each kind the nearest three in each dimension, where each is and what an order
can fetch there. In the overworld that is how far from the base; in the nether, how far from the portal by the base's
place there (its coordinates divided by eight), else the coordinates.

**From a stocked base**: an order that names its base's bed and starts within 16 blocks of it first looks into every
chest and barrel within 16 blocks of the bed (a double chest once), the nearest first, and takes from each one as it
goes what the order's deepest leg needs (a better piece found later is taken then, the worse one may stay in the bag): the
best armour, sword and pickaxes the chests hold, a shield, food, blocks, torches, a water bucket, a bow and arrows,
flint and steel, and for the nether also golden boots, obsidian, a bed, sticks, a slime ball and up to four potions of
fire resistance (drunk, splash or lingering, the long ones first; water bottles and other potions are not taken for them). Once every chest is looked into, it also takes what the
order's own recipes need that the base holds, as much as they need: for 4 warped hanging signs the chains, or the iron
for them (the autopilot's switch `pack_order_makings`, on by default). The elytra and rockets come along only when the order may
travel far: for something found by its biome (**Far biomes**), or at a place 300 blocks or more from the bed
(`pack_elytra_far`). An order into the nether takes a second shield, for when the first one breaks
(`pack_spare_shield_nether`). An order for apples or saplings takes a hoe, or the iron and sticks to make one: leaves fall
much faster with it (`pack_leaf_hoe`). All three are on by default. An item the autopilot fetches in the nether (glowstone dust, quartz, soul sand, nether
wart, magma cream, blaze rods, netherrack, nether bricks, basalt, blackstone, the nether woods, shroomlight, ancient
debris, and what is made of them) counts as a nether order, whatever other way there is to it. When none of those is fire resistance, it also takes a magma cream, a nether wart, a blaze powder,
redstone and glass bottles, and brews up to three potions of fire resistance at a brewing stand within 16 blocks of the
bed before it sets out. With no magma cream in the base, it takes a slime ball and a second blaze powder and crafts the
cream there when the stand needs it (the switch `base_cream_home`, on by default); with the potions brewed, no slime ball
is looked for on the way. When an order needs blaze rods and the base has neither the potion nor what brews it, the buddy takes up to 96 of the
base's gold ingots (48 for one or two rods) along to trade with the piglins for fire resistance, and digs only the gold still missing (the switch
`pack_trade_gold`, on by default). For an order of magma cream the buddy first crafts it at the base:
one cream from each slime ball and blaze powder, those in the bag and more taken from the base's chests, up to the order's
count. Only what the base lacks is hunted in the nether (the switch `cream_order_home`, on by default).
For an order of nether bricks (the block), everything but the digging happens at home: nether bricks and netherrack in the
base's chests are taken first; the rest of the netherrack (four for a block) is dug in the nether by the portal and kept
the whole way home. It is smelted only by the bed, in the base's furnaces within 24 blocks of it, two at once when the base
has two (128 netherrack cook in about 11 minutes, not 21), with coal from the base's chests, and the bricks are crafted
into blocks there. Nether brick blocks within 56 blocks of the buddy in the nether are mined first; farther ones are left
(the switch `bricks_home`, on by default).
The glass bottles are filled at water near the bed, or at the water bucket's water, poured where it washes nothing away and
scooped up again. A stand with someone else's bottles in it is left alone. When the brew cannot be done (no stand, the
makings short, two minutes without progress), the potions are traded or brewed on the way as before. The autopilot's plan
starts from that bag. A nether portal that stands near the base, or anywhere in the loaded world around the buddy, is
used; one is built only when there is none (the switch `base_portal_known`, on by default). For an order into the nether
with no portal within 48 blocks of the bed, the portal is made at home before the buddy sets out: a frame of ten obsidian
from the base, or with fewer, a portal cast from the base's lava buckets and its water bucket (the pass takes as many lava
buckets as the obsidian leaves short, and 64 cobblestone for the cast; the obsidian goes into the frame's sides). It stands
on firm, natural ground 19 to 32 blocks from the bed, outside the 16 blocks the order keeps whole, and is lit; the buddy
goes into the nether through it and comes back by it. While the cast goes up the buddy never stands in the frame or the
portal's opening. A cell that cannot be cast from one spot is tried from another; after three spots fail, the buddy mines the
cast obsidian, takes it to the next site and builds with it there. When a step takes the buddy through the new portal
early, the order goes on from the nether. With neither, the order finds its way in the world as before (the switch
`base_portal_cast`, on by default). Under the base's ground with no blocks to climb out with, the buddy may break natural
blocks of the base's ground after 30 seconds without a way out. The base's bed, or any bed in
the loaded world around the buddy, counts for the night's sleep in the same way (the switch `base_bed_known`, on by
default). Away from a bed the buddy digs in for the night: before sunset in armour under 15 points, and in better armour only
when phantoms are due, just before they fly, so a bed within 49 blocks goes first (`night_hole_late`, on by default). With the count in the bag the buddy goes back to the bed, through the portal it
came by when needed, and the order is done once it stands within six blocks of the bed. With nobody to hand the goods to
(nobody named, or that player not online), and always for an order that was asked first (the player who asked and the
one who gets the goods only hear where they are), the buddy first puts them into the base's chests: the ordered count, every
kind of a general name such as `log`, into the chests and barrels within 16 blocks of the bed, the nearest to the bed with
room first, more than one when one is full. A chest whose contents are not known yet is opened and looked into. While a
hostile mob is within 8 blocks, or under 10 health, the buddy shuts the chest and waits. After two stores that end short
(no room, a chest that will not open or cannot be reached) the order is done with the rest in the bag. The switch
`base_store_home` (on by default) turns the store off.
What the buddy took from the base for the order and did not use goes back into the chest it came from, or another one of
the base when that is full. A tool that was used, and what the buddy wears or holds in the off hand, stay with the buddy (the
switch `base_give_back`, on by default). An order given up in the overworld goes home first too, whether a search flight or a
hunt found nothing (`base_giveup_home`, on by default).
Food or blocks of the order used
on the way are got again. After three walks home that end without it (away from the bed, short of the count, or the
goods lost), the order ends where the count is in the bag. A death ends an order from a base: after the respawn the
buddy gives it up (event `died`, with the item, the count and where the things lie) and does not go back for them; a
`!obtain` sent by Telegram gets one line saying so, with the place. The bed is the order's only: it does not become the
buddy's base. A chest the game keeps shut (a block or a sitting cat on its lid, or on the other half's) is left
out, and so are ender chests and shulker boxes. A chest that cannot be reached or does not open within 15 seconds is
passed over for the rest of the pass. A chest or barrel is opened from a spot a player would stand on, within
reach and with nothing in between, the nearest first; from on top of it only when there is no other spot. A chest with an
item frame on it is clicked on a part of a face the frame leaves free, or on another face, with room to spare on every
side, so that a click a little off still lands; the walk to it ends where such a part is in view (the switch
`container_click_clear`, on by default; this holds for every container the autopilot opens, and for a painting, an armour
stand or a mob in front of one too). While the order runs, the buddy breaks and places nothing within 16 blocks of the
bed, except the ore of the ordered item and the cells the buddy dug out or built in during the order, such as a night's
shelter (the switch `base_own_cells`, on by default), so the way out of a shelter stays open; the water of a dunk when it
burns is scooped up again. Shut in there (ten seconds with no way to anywhere) or hurt by lava or fire, the buddy may put
blocks into lava, fire and air near the bed; still shut in thirty seconds later, also break stone, dirt and other
natural ground, never a chest, a bed, a door, glass or what the house is built of. The rule holds again ten seconds
after the buddy has left that spot (the switch `base_guard_give_way`, on by default). Without `base` nothing of this
happens.

**Costly things**: a death on the way loses what the buddy carries, so the costly things can stay at home. Nine switches,
all on by default: the elytra (with its rockets), diamond armour, netherite armour, diamond tools, netherite tools (both
with the swords), enchanted gear (any piece with Mending or Unbreaking), totems, potions and shulker boxes (with what is
in them). Switch one off and the player's own pieces of that kind stay at the base:

- the buddy takes none of them from the base's chests, also not when it sits beside a plain piece of the same item;
- before the order packs from the base, what the buddy wears or carries of them goes into the base's chests, the
  nearest to the bed with room first, and the next best (iron armour, an iron pickaxe) is taken instead;
- with potions off, no fire resistance is taken or brewed at home for the order;
- with the elytra off, an order for a far biome walks instead of flying.

What the buddy makes or finds on the way is its own and is used: an order that needs a diamond pickaxe (obsidian) with
diamond tools off makes a new one on the way, and its notes say so. With no room in the chests, or a chest that will not
open, the piece comes along, and the Telegram reply or the whisper says so. With no base set nothing can be left behind: the notes of the order say what comes along,
and a no keeps it at home. The notes also say what a switch off means for that order ("The elytra is switched off: walks
to the jungle instead of flying, which takes longer and comes home less often.") and that the estimate is for orders
with the full kit. A mace or a trident needs no switch: the kit takes neither.

Say it in the panel (**Obtain items**, **Costly things on every order**), in Telegram (`!obtain exclude elytra`,
`!obtain include elytra`, `!obtain exclude` alone lists what stays) or by whisper (`obtain exclude elytra`). The things
by name: `elytra`, `totems`, `potions`, `shulkers`, `enchanted` (or `mending`, `unbreaking`), `diamond armour`,
`netherite armour`, `diamond tools`, `netherite tools`; `diamond` or `netherite` alone means armour and tools both, and
`elytra and totems` names two. All of them set the same switches, and so does `!set obtainUseElytra off` in
Telegram: a change reaches an order that waits for its yes at once (its estimate and notes). The switches act on
orders the autopilot plays.

An order can carry its own choice, for that order alone: `get 9 blaze rods without totems`, `!obtain 9 blaze rods without
potions but with the elytra`, or with the yes: `yes, but without totems`. In the panel it is **Costly things on this
order**. The switches stay as they are, and the choice holds until the order ends, also after a restart. The question
repeats it ("9 blaze rods without totems"). A word that names no costly thing is said back in the notes; a yes with such
a word after `without` starts nothing. In a command the choice is `"without"` and `"with"`, lists of the switches' names
or words.

A chest out of reach, or one whose opening was given up twice in ten game minutes, is not walked back to for an item: the
item is made or mined instead (the switch `container_given_up_skip`, on by default).

A count runs from 1 to 2304 (a full inventory). Only the panel's trusted players and the bridge's admins can order.

While an order runs, following is off. When the items are there the buddy brings them to whoever ordered them,
following that player and throwing the stacks at their feet the way a dump does (watched, picked up and thrown again,
three tries). With nobody named, or a player who is not online, the buddy keeps them and stays put, watching; an order
from a stocked base puts them into the base's chests first.

An order that was asked first says where the goods are when it is done, and claims a delivery only when one begins:

- With a base it uses: "Done: 8 oak logs are in the chests at the base.", or the count in the chests and the rest in the
  bag where the store came up short. Never handed over.
- Without one: "Bringing them to you now." when the player who gets them is online and in the buddy's world, and the
  buddy follows that player for it. The buddy keeps them and says where, with why, when that player is offline or too far
  away, the buddy was told to stay or keeps a base, or AFK mode comes back on at the end of the order: "Done: 8 oak logs.
  Alex isn't online, so they're in my bag at 120 64 -30."
- A player who has left gets no whisper; Telegram and the panel still show the end.
- A whisper waits while the buddy is dead and goes a moment after the respawn, so the line of a death arrives (to a
  player still online then).

An order is kept in `obtain.json` in the exchange folder and taken up again after a restart. `obtain-items.json` holds
the list of what can be ordered, written once at every start. The places the buddy has seen are kept in
`places/<server>/<dimension>.json` (the format is in the code, `PlaceBook`), the structures in
`places/<server>/<dimension>.structures.json` (`StructureBook`), and the panel's list of both in `places.json`; each is
written at most once a minute.

Events of type `obtain`: `asked`, `dropped`, `costly` (a costly thing switched by words: `verb`, `changed`, `off`, as
the settings' names and in words, the `unknown` words, and `waiting`, the order a change reached while it waited for its
yes), `start`, `resumed`, `step` (what is being done now), `step done`, `failed`
(a step that did not come off, and why), `gives up` (with the reason), `stop` (for an order that was asked also `end`:
`stopped`, `replaced`, `gave up`, `interrupted` or `died`, and for a give-up whose reason a player knows `why_said`, such
as "the buddy found no slimes"), `done` (for an order that was asked also `goods`: `chests`, `chests and bag`, `bag`,
`bringing` or `unknown`, with `kept`, why goods to hand over stay in the bag, and `x` `y` `z` `world` where the bag is;
then `keeps` with that why), `status`, `plan`; from a base
also `base`, `home first` (`phase` `begin`, `try` when a way home got no nearer the bed for 80 seconds and
begins again, `end` by the bed, or `gave up` after three tries or four minutes without getting nearer; the order then
gives up), `pack`
(`took` and `missing`: what the pass took and the lines the base lacked; with a costly thing switched off also `left`,
what went into the base's chests first, `along`, what of it still comes along, and `left_why`), `brew home` (`phase`
`begin`, then `end` with what was brewed or why not, or `skip` with why), `got` (the count in the bag), `home` (at the
bed), `home short`, `home again` and `the walk home dropped` (a try of the walk that did not end it), and `home failed`
(the walk given up), `store` (once per chest the goods went into: `item`, `count`, `x`, `y`, `z`), `store waits` (with
why), `store again` and `store failed` (with why; the goods left in the bag); `home spawn` (an order that slept in a bed of
its own left the respawn point there: the base's bed clicked by day, `result` `set`, `there already`, `not in time` or
`no free bed`); `done` then says how many were `stored`. The autopilot's own lines come as
events of type `alto` and go to the panel's Activity tab. With `places_known` on, an order given no place says the
place it takes from memory: `place` with `from` `memory`, the `biome`, `dist` (blocks) and `inside` (inside the biome
rather than on its edge); a place known but too far is `place unused`.

## What the mode may use, and what it will not do

- From the base: an order may take everything its steps need from the base's known chests, diamond tools too. The base's
  own chores keep their own rules.
- **Safety before the item**: rather give an order up, with its reason in the panel and on Telegram, than take a chance
  of dying. An order with no safe way is given up.
- **A server's rules**: a dig or a placement the server refuses (a claim) is read from chat and not tried there again
  for a while. The mode sends no server commands of its own; anything a server does by command is its profile's.
- **No x-ray**: an ore counts only where the buddy can see it (it touches air or a fluid). On a server with an anti-xray
  plugin every hidden block can be a fake ore, and chasing those is how a bot that reads every block gets stuck. On a
  server without one, reading hidden blocks would be x-ray, against the rules of many servers. So the first stone never
  comes from a cave seen far below through such blocks: with no stone in reach, the buddy digs a pit at the feet until
  the stone shows. The same holds for the other blocks an anti-xray hides, such as glowstone, nether bricks and magma
  blocks: one counts only with a face open to air, a fluid or a block the eye sees through, and one that turns into
  rock as the buddy digs near it was a fake and is not tried again.

## How it works

With the autopilot (Baritone with AltoClef) in the mods folder, the work is split:

| who | what |
|---|---|
| the autopilot, its `#get` and catalogue | an order for an item it knows, whole: planning, walking, mining, crafting, smelting, food |
| the autopilot's chains, on for the whole order | fighting (mob defense), eating, out of lava, fire and water, a bucket under a fall |
| Baritone | walking and mining for the buddy's own steps (paths, digging through, building up, bridging, falls into water) |
| the buddy | the order itself (panel, Telegram, exchange file), its status, a stop and the delivery; the kit before a danger; the night; an item the autopilot does not know (the elytra), planned by the buddy, with every step of it that the autopilot knows handed to the autopilot; a server's rules; the base's chests |

While a task of the autopilot's runs, the buddy's own layer stands down: fight, flight, creeper shield and meals, the kit, the
night's hole, out of the water, digging out, throwing junk away, the brink. Without the autopilot the buddy's own planner,
steps and walker do it all.

Fire is danger to the autopilot's chains: with fire where the buddy's feet or head are, or a burn with fire or lava beside
it, the buddy steps out to the nearest spot out of the fire at once, whatever it was doing, and puts the water bucket down
if it keeps burning. Not under fire resistance. After two steps out of the same fire within a minute, the third time the
buddy stands still and punches the fire out, also when it only lies beside the way.

Low on air with no surface straight above, the buddy looks for the way to the nearest air through the water, round corners
too, and swims there before anything else.

The autopilot acts only while the mod is on, on a server the mod may play on, and while the panel neither steers the
buddy nor holds its inventory. Otherwise it stops at once, fights and meals included, and Baritone's walk with it; the
order carries on when that is over.

The buddy's own parts, all in `net.milenco.buddy.client`:

- **Knowledge** (`VanillaData`, `Recipes`, `Drops`, `Nature`): the recipes (crafting, smelting, the stonecutter,
  smithing), what every block and mob drops and what a block takes to break, read at the start from the vanilla data in
  the client jar (`data/minecraft/recipe`, `loot_table`, `tags`). No data of Mojang's in git, and right by itself for
  another version. `Nature` says where a block or a mob is found (dimension, kind of place, best height) with a guess of
  its cost, and a small list of its own covers what has no recipe or drop (an elytra: an End ship's item frame).
- **The planner** (`ObtainPlan`): pure, without the game, and tested. From what the buddy carries and the base's chests
  it works out the cheapest way to the item (craft, smelt, mine, kill, a chest), with the tool, station and fuel each
  step needs before it. It is asked again after every step, so a step that brought more or less than planned changes
  the rest. A way that fails is left alone for a while and the planner takes another.
- **The steps** (`ObtainSteps`), each with a start, a tick and an outcome (done, or failed with a reason): take from a
  chest, craft in the 2x2 grid or at a table (placed when there is none near, picked up afterwards, also when that craft
  was the last of its task), smelt (a furnace placed or found, fuel of one kind, never blaze rods or a bucket, waiting,
  taking out, given up once the furnace makes no more), break blocks of a kind (seen, or searched for), kill mobs, pick
  up drops, fill a bucket, cast obsidian in a mould, build and light a nether portal, find the stronghold by eyes of
  ender. A table or furnace with no step nearer to it from where the buddy stands is left alone for five minutes.
- **Searching** (`BlockScan`, `Stronghold`): the blocks the client has in its loaded chunks, an ore only where it
  touches air or a fluid; mining at the depth an ore is common, by a staircase, never straight down; outward to new
  ground otherwise, in a widening spiral, remembering the places already searched. A mine whose search finds no way on
  twice in ten minutes digs a tunnel of its own there, crosswise to the old one; the second time near the same place,
  that depth is given up. A craft or a pickup in between does not make the mine forget its own tunnel. The stronghold is
  where the lines of two throws of an eye of ender cross.
- **The kit** (`ObtainKit`): what the buddy carries before a step of a kind (below).
- **Staying alive** (`ObtainSafe`): what Follow's chain does already runs first (air, fire, creepers, a fight, getting
  loose, doors, the hunger guard), and on top of it the rules below.
- **Where it runs**: a step in Follow's chain (`Arbiter` name `obtain`), after the survival steps and before the
  following, with a job in `Jobs.Job` so that mod off, the panic and a farm switched on stop it too.

## The way to an elytra

There is one route for every order: `#get elytra` and `#get dragon_egg` are the far ends of the same tree that gets a
stack of torches. What the buddy has comes first (the bag, then the base's chests), the world after that.

1. Wood, a crafting table, wooden and stone tools, food, coal and torches, a shelter for the night.
2. Iron from caves or a mine, a furnace, iron tools and armour, a bucket, a shield, flint and steel, a bed.
3. Diamonds (deep, away from lava), a diamond pickaxe, obsidian (mined, or cast with water on lava).
4. The nether: a portal, gold against piglins, ghasts and lava, a fortress, blaze rods, ender pearls from endermen or
   bartering, back.
5. Eyes of ender, two throws apart to place the stronghold, digging down, the portal room.
6. The dragon: the crystals shot, hits when it lands, its breath avoided, never at the edge.
7. The gateway, the outer islands bridged, an End city with a ship, shulkers avoided (levitation), the elytra taken,
   back through the exit portal and home.

## The kit

A danger is only met with the gear for it. Each gate holds for its own kind of step and every kind below it, and what a
gate lacks is fetched by safer steps first, all of it planned together.

- **Underground**: a crafting table, wood (or sticks), a sword (a stone one as soon as there is stone in the bag) and a
  spare pickaxe.
- **The deep** (diamonds): armour as the iron comes (a shield from the first ingot, then the chestplate, the leggings,
  the helmet and the boots, each as soon as there is iron for it; copper in an empty slot meanwhile), a good sword, a
  water bucket, torches, blocks, food, three stone pickaxes with a table and sticks so that the rock wears out the cheap
  tools, and a bed when there is a sheep near or wool in the bag. The pieces of wood (the stone pickaxes, a table and
  planks) only near the surface of the overworld, where the trees are; in the nether the iron pickaxe does.
- **Pickaxes in a mine**: the diamond pickaxe is kept for the ores that need it. Rock is dug with a stone or iron one;
  with none left, the buddy makes a stone one on the spot from the mine's stone. Two sticks and three planks stay in the
  bag for the next pickaxe. With no wood left the buddy goes up to the surface for logs, and a mine for gold or slimes
  never starts without a pickaxe better than wood. Before such a mine goes down, the buddy makes two pickaxes better than
  wood besides the diamond one and fetches the wood for one more, on the surface. With no pickaxe better than wood left
  down there, the buddy walks back up the way down before climbing by hand, or makes the next one at a crafting table
  within 21 blocks.
- **The nether**: full armour with a golden helmet worn (the piglins leave the wearer be) and a spare one in the bag, a
  diamond sword when the diamonds are in the bag, 48 blocks, flint and steel, and food to 160 points. Torches and the
  water bucket are the overworld's. A potion of fire resistance in the bag is drunk when fire is about, and it stops all
  fire damage: burning, the blazes' fireballs and lava. In lava or on fire, that drink goes first: the fights pause and
  the hand keeps the bottle until it is drunk, while the way out of the lava goes on (the switch `fire_drink_hold`, on
  by default).
- **A totem of undying** on an order that goes into the nether, when the base holds one and the costly switch `totems`
  is on: one comes along. Low on health in a run, or when the next blow or a tick of fire or the wither would kill, the
  buddy holds it in the main hand, so the game uses it (the switch `totem_hand`, on by default).
- **The brew**: with the autopilot the nether kit also takes three water bottles and a redstone
  dust, each a piece of its own and filled in the overworld, the redstone tried once an order. In the fortress the autopilot's
  blaze hunt then picks up a nether wart and a magma cream when they are close by and, with two rods for the stand and
  its fuel, brews three potions of fire resistance (eight minutes each). Without water bottles in the bag it brews nothing.
- **The route for blaze rods**: with the autopilot an order of blaze rods goes through the nether in a fixed order.
  1. Into the nether.
  2. Gold to any piglin met until one throws a potion of fire resistance. The search starts in the nether wastes and
     widens until all the gold is handed. It stops early only after ten minutes with no piglin known (one seen free to
     take gold in the last minute and a half), or twenty with piglins about and none taking gold. A piglin is passed
     over only while a hoglin is within 12 blocks of it or of the buddy: by a piglin just seen free the buddy waits, and
     fights a hoglin that comes. A piglin the buddy cannot get to in a minute is left alone. With a magma cube within 6
     blocks the buddy hands no gold and walks away from the cubes first. A potion thrown beside lava is fetched from a
     block with no lava next to it. A magma cube seen on the way is killed for its cream.
  3. To the fortress for a nether wart and a magma cream, both. A magma cube in sight is hunted first, and kept after
     until it is dead or out of reach; then a nether wart the buddy knows of within 150 blocks of the spawner: the buddy
     walks straight to it and breaks it, and gives it up only after a minute with no step closer, or half a minute
     beside it unbroken. With nothing in sight at the fortress, the buddy walks round the spawner in three rings, 32, 48
     and 64 blocks out, to see more of it. This ends with both in the bag, or when the rings are walked or ten minutes
     pass at the fortress (within 80 blocks of the spawner) with neither found, fights included. For its cream the buddy
     hunts only a medium magma cube it can walk to, with no other cube within 6 blocks of it, and only at 14 health or
     more; it leaves a field of cubes alone. The buddy does not camp at the spawner yet: a blaze that sees it is walked
     away from, and only one within a sword's reach is hit.
     A spawner the buddy finds no way to is given up for the run. One given up with fewer than 48 blocks in the bag is
     walked to again once the bag holds 96: the bridge to it stands.
     With the switch `camp_refill` (off, under test) the buddy does not let it come to that: with 8 blocks left on the
     bridge and more than that to go, the buddy walks back to firm ground, digs netherrack, basalt or blackstone there
     and goes on over the same bridge, twice a fortress at most. The place for it is the last one on the way with no drop
     near it, up to 80 blocks back; with none known, the last one 8 blocks in from the shore.
  4. The first two blaze rods, at the spawner with no pillbox while the potion is kept. The potion goes down when the
     blazes come at the spawner, not for a blaze on the way.
  5. Shut in the pillbox by the spawner, the brew of three potions of fire resistance. Until the brewing stand is
     made, the last three cobblestone (or blackstone) in the bag are kept for it and never built into a box.
  6. The rest of the rods under the brewed potions. The order's count stays in the bag; the two rods for the stand
     and its fuel come on top.
  7. Back to the overworld through the portal the buddy came in by, while there is a way to it; otherwise through the
     nearest portal seen. A portal with no way into it is not tried again. With no other block to place, the walk out
     builds with the cobblestone in the bag, three kept for the stand while a brew is still to come. The order is done
     there. With no portal known, it ends in the nether.
  When the gold gives no potion, the buddy fetches the cream and the wart, gets the first two rods without the potion,
  then brews as above. Without the cream or the wart, there is no brew: the rest of the rods come without it. A potion
  kept for the blazes goes down on the way only when life is at stake: in lava for two seconds or at 12 health, or
  burning at 10, a thrown one in the middle of a fight too. At the spawner it goes down in lava at once, or when the buddy burns and the health falls. No pillbox
  goes up where nearly every blaze would see it built: the buddy builds one out of the spawner's range where one fits,
  and otherwise fights from the open. A ghast's fireball is punched back only while it is more than about three blocks
  off; closer, the shield goes up. On a one-wide bridge or pillar over the lava sea the shield stays down, as the blast
  pushes the buddy off all the same: there every ball in reach is punched back. With a ghast in sight, or one seen in the
  last three seconds, the buddy neither bridges nor stands by a drop of about ten blocks or more, or over lava: it goes
  back to solid ground with room on all sides, four blocks from any drop, and waits there until the ghast is dead, 64 blocks off or out of sight for ten
  seconds, two minutes at most. The same ghast sending the buddy back into cover within half a minute doubles that wait,
  to 20 and then 40 seconds, in the same cover. When the walk to the spawner gets stuck twice at the same spot out over
  the lava sea, with the spawner ten or more blocks below, the buddy first goes down to the spawner's level: onto the
  fortress floor when it reaches the buddy's side, otherwise to firm ground at that level, digging down through the rock.
  The walk goes on from there; with no step closer in a minute and a half, it goes on as before.
  In the nether the buddy also builds with the logs in the bag once every other block is used up.
- **The End**: a bow with arrows on top.

A piece of the kit may take ten game minutes and three more for each ingot; a piece that did not come is not asked again
for ten game minutes, while the others go on. The golden helmet for the nether is never given up: the order waits for
its gold. The trade's gold goes on past its time while the gold in the bag rises, until 20 minutes pass with no rise;
all its tries together take six game hours at most. A stock of eight or more (food, torches, blocks) counts as enough at three quarters. A tool or piece of armour
at its last tenth counts as gone, so a new one comes while the old still works; a shield at its last uses gets a spare
in the bag, before the food run when the iron and the wood for it are in the bag already. With the autopilot the portal into
the nether is built from the bag's obsidian when it holds ten and flint and steel, where the buddy stands; otherwise it
is cast with a bucket of lava and one of water. A frame begun and left (a food run broke in) is finished where it
stands; under the ground the buddy climbs to the surface first, under a sea the frame goes into the rock. The frame is
lit once its inside has stayed clear for half a second. A frame begun is finished before a food run or a night's sleep;
the food comes after, before the buddy steps in. A fire beside an obsidian frame is punched out, never put out
with water, which would flood the frame. With the bag full, the autopilot makes room by
throwing what no task uses; the brew's things, the portal's, the golden helmet, the shield, the water bucket, blaze
rods, ender pearls and golden apples are never among them during an order.

## Taken along on the way

With the autopilot, a cluster of blocks the order or the kit still lacks, seen close to the way, is mined on the way when it
is worth the detour: what it brings, in seconds saved, against what the detour costs, both measured alike.

- **What counts**: iron, coal, gold, copper, diamond and redstone ore, gravel for flint, and logs while standing under
  the open sky; only in the overworld. Counted as the autopilot would mine them for the order and the kit's missing pieces.
- **What one is worth**: the seconds coming back for it later would cost, with none in sight (raw iron about 30, coal
  20, raw gold 80, a diamond 230, a flint from gravel 160).
- **How urgent**: in full what the gate ahead lacks (armour, the shield, the swords, the golden helmet and the diamond
  sword for the nether) and the buddy's own step; at 0.6 the rest of the order and the kit's stocks (torches, the water
  bucket, flint and steel). Past the need, a reserve of half as much again counts too, from 0.5 down to nothing: with
  ten iron needed the eleventh counts half, the sixteenth nothing. Nothing needed, nothing in reserve.
- **What it costs**: the walk there and back at four blocks a second, breaking the blocks with the best tool in the bag,
  a second for the drops and three for picking the order up again.
- **Taken** when it is worth at least twice what it costs; of several, the one that gains most. The nearest block is
  never further than 32 blocks of walking (a block up or down counts four).
- **Only blocks in sight**, within 16 blocks of the eyes, so an ore behind a wall is never walked to. Never a block with
  lava beside it, never gravel under a column of more than two over the head, never without the pick an ore takes,
  never with three free slots or fewer unless the drop stacks.
- **Never** with monsters about, under six hearts, in water, lava or fire, at night under the open sky, while a portal
  goes up, on the boat, the trip home or a food run. A fight or a meal ends a detour at once.
- **Not round in circles**: a detour gets 30 seconds and stays near where it began. A cluster it gave up on is left
  alone for five game minutes, and after each detour five seconds pass before the next.

Drops on the floor are taken along the same way: anything the order or the kit still needs, lying in sight within
the same reach, raw or made (a raw iron, coal, a flint, an iron ingot, a piece of armour). A made item is worth what
went into it: an iron ingot its raw iron and an eighth of a coal for the smelting. The cost is the walk there and back,
a second for the drops and three for picking the order up again. Drops lying together are one detour, and only those
are picked up. Never a drop in water or by lava, never one the autopilot's own task is already after, never junk the buddy
threw away; a drop it could not get is left alone for five game minutes.

Food is weighed the same way, in food points: an animal that is food (a cow, a pig, a sheep, a chicken), grown, in
sight, within the same reach and at most four blocks up or down, is hunted when the points it gives are worth it.
A point is worth five seconds, about what a food run costs a point. The points count in full under the mark where a
food run would come (120 for an order into the nether, 24 otherwise), at 0.6 up to what a food run gathers (160 or
60), and as the reserve up to half as much again (240 or 90). A cow ten blocks off with a food run near is worth 80
seconds against some twelve for the walk and the kill. Animals standing together are one hunt, and only those are
hunted; their meat is picked up.

## Staying alive

- **Never without the survival layer**: after an order out in the wild the buddy stays in Follow's chain and fights
  whatever comes. After an asked order that watch ends in the buddy's base, following nobody: the base's chores, bed and
  fights go on there as before the order. After an order given up in the night the hole still stays shut until the
  morning.
- **The night in the ground**, without iron armour: from 11500, before the dusk, to 1000 (a thunderstorm counts as
  night). Three blocks down under the open sky and shut, or underground the open sides shut right there; out in the
  morning once nothing waits at the hole's mouth. Deep under the ground the night changes nothing and the work goes on.
  A bed in the bag skips the night where the server lets one sleeper do that. Where the night did not pass in it (others
  on the server awake), it counts for nothing until the next night: the step then says the bed did not end the night. With no way to shelter left (too few blocks,
  nothing to dig by hand, no log within reach) the buddy does not wait in the open: the order goes on, its wood brings
  blocks, and the shelter looks again once the bag holds 5 blocks or logs, or 16 blocks from where it last looked.
- **Digging in on the spot**: with no three blocks of ground underfoot, two down right there and a block over the
  head, never a walk to another spot first. Not over water or lava, a cave or a drop, and not into stone without a
  pickaxe: then the next spot within two steps, else the walk to ground that will do. Any full block in the bag counts for
  the walls and the top (logs, planks, stone, dirt), the junk blocks first; sand and gravel do not, nor a crafting table,
  furnace, chest or bed. A block goes against a crafting table, a loom or another block a click would use only when no
  plain block is in reach, and then crouched, as a player places one there.
- **Sleep only outside**: the autopilot's bed at dusk goes down only outside in the overworld. Deep under the ground the buddy
  does not sleep (phantoms come only under the open sky); back outside at night, the bed goes down at once.
- **Hurt**: under half health with no fight on and food to heal by, a hole until healed; with nothing to eat, food first.
- **Fight or flight by numbers**: the time the best weapon in the bag takes to kill what comes against the time they
  take to bring the buddy to two hearts, armour counted. A fight that would be lost is run from in the open, never down
  a tunnel and never where there is no way away; a flight that still takes hits from a monster, or that turns back
  toward what it ran from with a monster on its heels, ends in a fight. A run never ends in a corner with a wither
  skeleton beside it.
- **Cornered with no weapon**: no bare-handed fight. A block goes between the buddy and the monster, or the buddy digs
  two down and shuts the top, and waits there. Only with no block and no ground to dig is it the fight.
- **Shooters**: from skeletons and the like, a hole three down right there, or walls built of the blocks in the bag, the
  shooters' side first, kept while one is about. A drowned with a trident counts as a shooter. Under the ground monsters
  on their way are walled out at once. Hit at arm's length inside the walls, the buddy fights.
- **Skeletons above ground and in caves**: under 18 health with a skeleton, stray or bogged in sight within 16 blocks, the
  buddy never stands in the open, healing or not: a block from the bag goes on the line between them at head height (the
  feet's under it where needed), else the buddy digs two down and shuts the top. No run through their arrows. The meal and
  the healing happen in cover; out at 18 health, or once none is within 20 blocks for 5 seconds (at night only at full
  health). At 8 health or less, a cover that fails (arrows still get in, or no block of the walls goes in) becomes a hole
  two down with the top shut where the ground digs, in place of a run. The buddy walks up to
  one only with 16 health or more, a sword, some armour on and no second one in sight. The nether keeps its own rules.
- **Witches**: a witch's throw, or poison with a witch within 16 blocks, sends the buddy into the same cover: two down with
  the top shut, or blocks round the head where the ground will not dig. No run from a witch, except in water or with lava
  close. The buddy eats in cover and comes out once the poison is over, the health is back and no witch has had the buddy
  in sight for 5 seconds. A witch still within 10 blocks then is walked up to and fought at once, before its next throw,
  and so is a witch just seen, before any cover (the switch `witch_strike`, at 3 by default; 0 is off). It takes 16 health
  (18 when poisoned), a sword or an axe, and nobody else in the fight except one skeleton or stray, in 16 armour or more. A witch within reach is fought with a sword or an axe when no other shooter has the buddy in
  sight, and with bare hands too when the buddy is cornered. While poisoned, a witch 5 blocks or more off, or out of
  sight, puts off no meal, and under 10 health a golden apple goes down.
- **Blocks round the head**: on flat ground the buddy first steps to the middle of the block, then puts up the four sides
  and a block on top of one of them, placed at the top of a jump, so the roof over the head has something to go against.
  Shut in like that, or in a hole with its top shut, a zombie or spider at the walls is no reason to come out; one that
  hits through a gap is hit back from inside.
- **Riders**: a zombie on a horse, or any monster riding another, outruns the buddy, so the buddy never runs from one on
  foot. With a sword or an axe and 14 health or more the rider is fought; otherwise the buddy digs in, or puts the blocks
  up round the head, on the spot, and stays there until no rider has been within 16 blocks for 5 seconds.
- **Wither skeletons**: one is fought, two or more are run from. Cornered by a pack, the buddy fights on with the shield
  until none is in reach, and does not run off through the rest after the first kill. After a run the one that comes on
  alone is fought, and a pack that closes in again is run from again, at most twice in three minutes.
- **Places to avoid**: where a patrol of pillagers was seen (twenty minutes) or the buddy was shot (ten), no search
  leg, no ore and no animal within 48 blocks.
- **No meal with a monster in pursuit** within ten blocks (a wither skeleton: fourteen) or a shooter in sight, unless
  only a bite can save the buddy.
- **Magma cubes from above**: when one jumps down on the buddy at an edge or on a bridge, the buddy stands still, turns to
  it and raises the shield before it lands. A blocked hit does not push, so the buddy stays on the bridge.
- **Edges**: no bridge over more than three blocks of nothing, and at a brink a crouched walk, so there is no walking
  off; getting loose never jumps beside a drop.
- **No climb tried for ever**: a step up (a jump onto a block, a ladder, vines) that runs out of time three times from the
  same spot within 30 seconds counts as failed, and the path goes another way where there is one (the switch
  `climb_timeout_cap`, on by default).
- **Water and lava**: in water underground, a walk to a dry cell; at night out of the water at once; a boat for more
  than 32 blocks of water ahead, but not while a nether portal is being built. A roof with water or lava over or beside it stays shut, and a block with lava beside it
  is never broken.
- **Up by a stair of the buddy's own**: a step only the surface has, taken deep under the ground, starts with a stair
  dug up to the sky, not a walk through the caves.
- **Tools renewed in time**: a tool or armour piece in its last tenth counts as gone, so a new one is made while the old
  still works; its last uses are spent only when nothing else breaks the block.
- **Food on the way**: an animal in sight is taken along by the same measure as an ore ("Taken along on the way"). A food
  run takes the animals within reach past its need too. At night or in a thunderstorm a food run starts only under 36
  points or when hungry and hurt; otherwise it waits for the morning. Before the nether the food bar counts wherever the
  portal goes up, under the ground too. A food run begun deep under the ground climbs to the surface first; with no
  pickaxe better than wood, back up the way down before climbing by hand.
- **In the nether**: little food to eat (under 36 points) means a trip home to the overworld for more (not with an order of
  four or more one short: the last one first, unless under 12 points), begun once nothing in sight is on
  the buddy and the fire is out (or the food is all but gone); away from the rim of a bridge or a ledge; never there
  without something golden on. With nothing golden worn or in the bag the buddy goes home for gold: on an order from a
  base it takes a golden piece from the base's chests (the boots first, walking to the bed when the portal is far from
  it) and puts it on in the nether. After two such trips with no gold the order is given up (event `gives up`).

## Settings

| setting | default | what |
|---|---|---|
| `obtainSopranoFirst` | on | an item the autopilot's catalogue knows is got by the autopilot whole; the buddy's own steps only where it has none |
| `obtainAltoSurvival` | on | the autopilot's chains fight, eat and get out of lava and water during an order |
| `obtainTakeAlong` | on | the autopilot mines what the order and the kit lack on the way, when it is in sight and worth the detour |
| `obtainBaritone` | on | the buddy's own steps walk and mine with Baritone when it is in the mods folder |
| `obtainUseElytra`, `obtainUseDiamondArmour`, `obtainUseNetheriteArmour`, `obtainUseDiamondTools`, `obtainUseNetheriteTools`, `obtainUseEnchanted`, `obtainUseTotem`, `obtainUsePotions`, `obtainUseShulkers` | on | the costly things (**Costly things** above): off, the player's own pieces of that kind stay at the base |
| `practiceFastTicks` | off | for a practice server run at a raised `/tick rate`: the client ticks as fast as the server |

On an order the buddy eats any food, raw meat too, not only the foods of `eatItems`.

## Practising on a server of your own

The mode is practised on a local server, where a death costs nothing. What such a server needs to know:

- The client takes the longer of its own 50 ms and the server's tick (`Minecraft.getTickTargetMillis`), so at a raised
  `/tick rate` the world runs faster than the player in it. `practiceFastTicks` lets the client take the server's tick;
  the client's frame limit caps it too (it runs at most ten ticks a frame). Five times the speed keeps both in step.
- What runs on the wall clock takes longer in game time at a raised rate: Baritone's path search (the buddy cuts its
  budget by the rate), and Paper's block-break clock, which makes every dig take as many times longer and needs a server
  plugin to count server ticks instead.
- Under Paper the difficulty is kept twice, in `level.dat` and per dimension in `data/paper/level_overrides.dat`,
  which wins.
- Paper's anti-xray (engine mode 2) on the practice server shows whether the search holds up on a real server.

A practice server that puts its world back after each run while the game plays on would let one run use what the run
before it learnt. With `fresh_run` set in the autopilot's `tuning.properties` (read again at each order's start), an
order starts as a first visit: with 1 every order; with a run token (any number above 1, the practice rig writes the run's
start in seconds) only the first order that sees the token, so a second order in the same run keeps what the first learnt.
Then the autopilot's known block positions, portals used, land and water chunks, bans, Baritone's
cached world of that server (in memory and its region files on disk), the brewing stand and portal frame it keeps, the
route's marks, the fortress sweep and its files, and the buddy's own marks (the portal room, the last open sky, failures,
bad stands, a bed refused, junk thrown) are forgotten, and so are the places and structures seen, their files too, unless `places_keep=1` (then the files are read again, before the order looks up a place in them). An order left open at a disconnect is taken up within the same
run and dropped when it belongs to an earlier one. Off by
default: a buddy on a real server keeps what it learnt. Every order's start writes one `run_memory` event either way:
each memory's size before anything is cleared, the positions known of nether wart, spawners, portals, chests, brewing
stands and a few stations, the farthest wart known, Baritone's regions in memory and region files on disk, and whether it
was cleared. A memory that can outlive an order is one registration (`RunMemory` in the autopilot, `RunMemories` in the
buddy); a guard test fails on a new static that is neither registered nor allowed with a reason.

With `tick_log=1` in the same file the buddy writes one `client_tick` event every 20 client ticks: the mean and the
longest tick of those 20 in ms (the whole client tick, the autopilot's work and the path searches it waits on included),
the ticks a second it managed and its frames a second. A practice rig reads it to tell a slow machine from slow work; off
by default.

With `sight_log=1` there too, the buddy writes one `seen` event for each slime and each swamp newly in view during an order:
where, the slime's size, how far, the biome. A practice rig reads them to see how often a slime comes by on the way; the
buddy does nothing with them, and what was seen is forgotten with the run's other memories. Off by default.

## Notes for developers

- The client jar carries `data/minecraft` (recipes, loot tables, tags): no recipe has to come from the server, which
  since 1.21.2 sends a client only the recipes it has unlocked.
- On 26.3 the client has no `MOTION_BLOCKING_NO_LEAVES` heightmap: it answers the bottom of the world. The ground is
  found from `MOTION_BLOCKING` downward past leaves, logs and plants (`ObtainSteps.surface`).
- A client is never told what a monster targets (`getTarget` is the server's); it is told whether a monster is
  aggressive (a melee monster's raised arms, a shooter's drawn bow, a drowned's raised trident). A skeleton shows it
  only while it draws its bow.
- `canSeeSky` is false in the top cell of water (the water takes a level of the light): deep in the sea a player seems
  to be under the ground. Look for the first cell over the head that holds no water.
- The client's clock steps back a tick or two when the server's time comes in: a time window needs some slack at its
  edge.
- The game refuses a block in a cell the player's own body is in, also half: a placer steps to the middle of its cell
  first, and a station's spot never touches the player's box.
- Crouched at the edge of a bridge a player leans over the gap, and the block position is the gap: count from the block
  stood on (`getOnPos`).
- A one-wide staircase needs the cell over the head in every column it goes down into, or the way back up is a jump
  into a ceiling.
- A thunderstorm is night for the monsters.
- Baritone's legit mine never goes down to the ore's height by itself (its step down is commented out): the buddy's own
  staircase takes it there first.
- macOS' file system does not tell `Pickup` from `PickUp`: never two class names that differ in case only, or one
  `.class` file overwrites the other.

## Status and limits

- From a stocked base, on normal difficulty: in practice ore, wood, stone, the nether's plain things, blaze rods and most
  mob drops come home about 9 times in 10. Something of a far biome comes home about 3 times in 10 when the buddy has to
  search, far more often once it knows a place. Slime balls seldom. Gunpowder comes fastest at night: a hunt that finds
  none in the ten minutes before nightfall goes on into the dark. The estimate at the order says it per item. From
  nothing to iron, diamonds and obsidian works too; the stronghold, the End, the dragon and an End city are in the plan
  and partly in the code, not yet proven in the game.
- **Salmon and cod**: the buddy swims after them by day in open water: under water with the sprint key, one blow a
  fish, up for air at half a breath, and on to other water after three misses (the switch `fish_swim`, on by default). The first water is the nearest in view where the fish lives: cod
  in the sea, salmon in rivers and cold seas. With a drowned with a trident, or three of any, within 24 blocks
  (14 from the shore) the buddy leaves the water for land on the other side and looks for fish 40 blocks or more from
  there.
- **Squid** (ink sacs, and the dyes made of them) are swum after the same way, in rivers and seas (`squid_swim`, on by
  default). A squid bolts from the first blow, so the one that was hit is followed for up to 15 seconds. Glow squid are not.
- **Away from the base an order takes what it needs where it stands, also out of a build.** Within 64 blocks of the
  base's bed only ground, small plants and leaves in the way are broken, and wool blocks are never taken anywhere.
  Farther off, logs, leaves or glass of a build, yours or another player's, count as free to take. Every asked order
  says so before the yes. Until this is better, order only where that is fine.
- **Fields**: a path prefers a way round farmland to a drop onto it, and the buddy does not sprint off a step with a field just past
  it (the switch `trample_cost`). With no other way the path still crosses, and a landing can trample a crop.
- A base the buddy cannot walk back to (high above the ground, behind a door it cannot open): the way home can fail. Home
  first gives up after a few minutes and says so; an order under way ends with the goods in the bag.
- The pack can take more than a small order needs. What is not used goes back into the chests, but a death on the way loses
  it: what you would not lose, switch off under Costly things.
- A server's anti-cheat can flag how the autopilot turns and digs.
- Not made yet: a way to fight wither skeletons that does not trade blows, healing during a fight, and a risk slider
  that lets an order choose a faster and riskier way where there is one (until then always the safe way).
- A crowd of blazes is still mostly fought blow by blow; a bow does not lead a moving target.
- Near a patch of sculk a branch mine can walk to and fro between the mine and its furnace for a while.

## Building

The mode compiles against the autopilot's jar (`autopilot/`, built by `./gradlew build`; see the development doc). The
jar is not inside the mod's: the image brings it and puts it into the mods folder beside the mod's.
