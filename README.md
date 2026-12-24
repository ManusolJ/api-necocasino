# Necocasino API

The server of [Necocasino](https://github.com/ManusolJ/necocasino), the casino of the
[Necobot](https://github.com/ManusolJ/Necobot) Discord bot. It logs players in with Discord, turns the
bot's points into chips and back, and decides what happens in every round and what it pays. Java 21,
Spring Boot and PostgreSQL.

## Running it locally

You need **Java 21** and **Docker**, running. You don't need the bot or a database: the API starts its own
in Docker, with the bot's tables already in it.

### 1. A Discord application, only the first time

Players log in with Discord, so the API needs an application of its own there, and a server to look
players up in.

> **Don't use the real Necobot application.** Resetting its token or its secret stops the live bot and the
> live casino.

1. In the [developer portal](https://discord.com/developers/applications), create an application.
2. On its **OAuth2** page, copy the **Client ID**, and press **Reset Secret** to get the **Client Secret**.
   Under **Redirects**, add this address and save:

   ```
   http://localhost:8082/login/oauth2/code/discord
   ```

3. On its **Bot** page, press **Reset Token** and copy the token. Discord shows it only once.
4. Add the bot to a Discord server of yours, a new one if you like. Open this address with your Client ID
   in it: `https://discord.com/oauth2/authorize?client_id=YOUR_CLIENT_ID&scope=bot`
5. Copy that server's id: search for **Developer Mode** in Discord's settings and turn it on, then
   right-click the server and choose **Copy Server ID**.

### 2. The `.env` file, only the first time

In this folder, make it from the example. The command is the same in Git Bash and in PowerShell:

```bash
cp .env.example .env
```

Open `.env`, **delete the `CASINO_FRONTEND_URL=` line**, and fill in these four. The `DB_` ones stay empty:
the API uses its own database here.

```
CASINO_GUILD_ID=the server's id
DISCORD_CLIENT_ID=the client id
DISCORD_CLIENT_SECRET=the client secret
DISCORD_BOT_TOKEN=the bot's token
```

To use the admin panel, put your own Discord user id in `CASINO_ADMIN_IDS` (several go separated by commas).
With **Developer Mode** on, right-click your name and choose **Copy User ID**.

Git ignores `.env`. Never share it, and don't save it under another name: Git would not ignore that one.

### 3. Start it

```bash
./mvnw spring-boot:test-run "-Dspring-boot.run.arguments=--spring.config.import=file:.env[.properties]"
```

In PowerShell, write `.\mvnw` instead of `./mvnw`. The first time takes a few minutes, while it downloads
everything. It is ready when it says `Started NecocasinoApplication`, and
<http://localhost:8082/actuator/health> answers `{"status":"UP"}`. Stop it with Ctrl+C.

Now start [the site](https://github.com/ManusolJ/necocasino#running-it-locally) and log in there.

### 4. Get some chips

A new player has none. After logging in, run this in another terminal and reload the page:

```bash
docker exec $(docker ps -q --filter ancestor=postgres:17 --filter label=org.testcontainers=true) psql -U test -d necobot -c "update casino.casino_players set chips = 100000"
```

It answers `UPDATE 1`. `UPDATE 0` means nobody has logged in since the API started. An error usually means
that a second copy of the API, or its tests, is running: stop it and try again.

The wallet shows 0 points, because points come from the bot.

**Every start is a new database.** When you stop the API, its players, chips and rounds are gone: log in
and get chips again. The good side is that you can change a migration you haven't published as often
as you like.

### When something goes wrong

| What you see                                            | What to do                                                                             |
| ------------------------------------------------------- | -------------------------------------------------------------------------------------- |
| `Could not find a valid Docker environment`             | Start Docker.                                                                          |
| `Port 8082 was already in use`                          | Another copy is running. Stop it.                                                      |
| `Config data resource 'file [.env]'` … `does not exist` | There is no `.env` in this folder, or it has another name, such as `.env.txt`.         |
| `APPLICATION FAILED TO START`, with a `Property: app.…` | That setting is missing or empty in `.env`.                                            |
| Discord says the `redirect_uri` isn't valid             | The address under **Redirects** has to be exactly the one above.                       |
| The site says your account isn't in the server          | `CASINO_GUILD_ID` isn't the id of a server you are in, or the bot isn't in it.         |
| The site says Discord isn't answering                   | The client secret or the bot's token is wrong. The API's terminal says more.           |
| You log in and the site asks you to log in again        | Use Chrome, Edge or Firefox. Safari may refuse the login cookie on `http://localhost`. |

## Before you push

```bash
./mvnw spotless:apply
./mvnw verify
```

The first fixes the format and the second runs every test. It needs Docker, but not the `.env`.

**Every push to `main` goes live**: GitHub runs the same checks and, if they pass, updates the server. If the
new version doesn't start there, the previous one comes back and the deploy fails. A
migration that has been published can't be edited any more: write a new one.

## Adding a game

A game takes two new files here: its rules in `games/`, and their test. Once they are deployed, an admin
adds its name, texts, risk and limits in **Administrar juegos**, in the site's user menu.

If several players share it, its rules also return a `TableRules` in `tables()`. `TableService` seats the players,
gives back what the ones who leave have paid and brings each table up to date, so the game only decides.
`HorseRaceRooms` has rooms with a code. When everyone picks in secret and then the turn is played, extend
`TurnTableRules`, which also has the clock and the pot: `LaserDuelRules` is the shortest example.

**Don't write a migration for the game's row.** If the game was already added by hand, that migration fails
and the API can't start.

[Making a game](https://github.com/ManusolJ/necocasino-games/blob/main/docs/making-a-game.md) builds one
from start to finish.
