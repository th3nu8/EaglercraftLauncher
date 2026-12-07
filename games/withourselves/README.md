# With Ourselves

An online social deduction game for Panes: 4 to 12 players on a space station. The **crew** finish tasks
around the station; the hidden **Doubles** take them out one by one, sneak through vents and sabotage the
lights and the reactor. Find a body or press the emergency button, talk it out and vote someone off.
The name, characters (round sprout critters), station layout and art are original to this game.

## Run it

```
npm install
npm start            # http://localhost:3000
npm test             # plays three whole rounds against the server with bots
```

Node 18 or newer. One dependency (`ws`). The server serves the client from `public/` and runs rooms over a
WebSocket at `/ws`. It owns every rule (roles, kills, tasks, meetings, votes, sabotage, win checks) and only
sends each player what they could see from where they stand, so roles and hidden players can't be read
out of the network traffic.

| Variable | Default | What it does |
| --- | --- | --- |
| `PORT` | `3000` | HTTP and WebSocket port |
| `HOST` | `0.0.0.0` | Bind address |
| `QUICK_WAIT` | `40` | Quick play: seconds after the first player joins before the round starts |
| `QUICK_FILL` | `6` | Quick play: bots fill the room up to this many players |
| `MIN_PLAYERS` | `4` | Fewest players (bots count) to start |
| `AFK_SECS` | `150` | Idle this long during a round and you're removed (an idle crewmate would block the task win) |

On the Panes server, `sh server/withourselves-setup.sh` (as root, from the repo) installs it to
`/opt/withourselves`, runs it as the `withourselves` service on 127.0.0.1:3210 and adds the nginx route
`/withourselves/`. Mist opens it from `versions/with-ourselves.html`, passing the player's Mist name.

## How a round works

- **Roles:** 1 to 3 Doubles (never more than a third of the room); the rest are crew.
- **Crew** win by finishing every task (ghosts keep working on theirs) or voting out every Double.
- **Doubles** win when they equal the living crew, or when a reactor meltdown isn't stopped in time.
- **Doubles** can kill (with a cooldown), travel through linked vents, cut the lights (crew vision shrinks
  until someone flips the switches in Power) or start a meltdown (two people must hold both Reactor panels).
- **Meetings:** report a body you can see, or press the button in Commons (limited calls per player).
  Discussion, then voting; the most votes is ejected unless it's a tie or skip wins.
- **Bots** fill seats: crew bots do tasks, report bodies they see and fix sabotage; Double bots kill when
  nobody is watching. In meetings, bots say what they saw and vote for who they saw, or who the chat
  names most, or skip.

Host settings (private rooms): Doubles, kill cooldown, speed, crew vision, tasks each, discussion and voting
time, emergency calls, whether ejected roles are revealed, and anonymous votes.

Controls: WASD / arrows to move, E use, Q kill, R report, M map, Tab tasks. On touch screens there's a
joystick and big buttons.
