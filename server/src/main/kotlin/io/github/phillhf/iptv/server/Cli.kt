package io.github.phillhf.iptv.server

import io.github.phillhf.iptv.data.Account
import io.github.phillhf.iptv.data.SourceType
import io.github.phillhf.iptv.data.friendlyError
import io.github.phillhf.iptv.platform.AppContext
import io.github.phillhf.iptv.platform.appVersion
import io.github.phillhf.iptv.update.Updater
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.util.UUID

/**
 * Einrichtung ohne Browser, für den Linux-Server im Terminal (`klartv-server einrichten`). Der Aufruf
 * `KlarTV-Server cli <befehl>` läuft neben dem Dienst; das Skript klartv-server hält den Dienst dafür kurz an.
 *
 * Geheimes (Passwörter) kommt nie als Argument, sondern über die Eingabe: Argumente sieht jeder Benutzer in der
 * Prozessliste. Ohne Terminal (Skripte, Tests) wird zeilenweise von der Standardeingabe gelesen.
 */
object Cli {
    val COMMANDS = setOf("benutzer", "port", "anbieter", "anbieter-liste", "status", "update-laden")

    private val stdin by lazy { BufferedReader(InputStreamReader(System.`in`, Charsets.UTF_8)) }
    private var input: BufferedReader? = null

    private fun ask(prompt: String, default: String = ""): String {
        print(if (default.isEmpty()) "$prompt: " else "$prompt [$default]: ")
        System.out.flush()
        val line = input!!.readLine() ?: throw CliError("Eingabe beendet.")
        return line.trim().ifEmpty { default }
    }

    private fun secret(prompt: String): String {
        if (input === stdin) System.console()?.let { c -> return String(c.readPassword("$prompt: ") ?: throw CliError("Eingabe beendet.")) }
        print("$prompt: ")
        System.out.flush()
        return input!!.readLine() ?: throw CliError("Eingabe beendet.")
    }

    class CliError(message: String) : Exception(message)

    /** Gibt den Rückgabewert für das Terminal zurück: 0 = gut. */
    fun run(args: List<String>, context: AppContext, dir: File, reader: BufferedReader? = null): Int = try {
        input = reader ?: stdin
        when (args.firstOrNull()) {
            "benutzer" -> user(Auth(context))
            "port" -> port(Config(File(dir, "server.properties")), args.getOrNull(1))
            "anbieter" -> provider(Core(context))
            "anbieter-liste" -> listProviders(Core(context))
            "status" -> status(Auth(context), Core(context), Config(File(dir, "server.properties")), dir)
            "update-laden" -> downloadUpdate(args.getOrNull(1) ?: throw CliError("Paketname fehlt."), File(args.getOrNull(2) ?: throw CliError("Zielordner fehlt.")))
            else -> throw CliError("Unbekannter Befehl. Möglich: ${COMMANDS.joinToString(", ")}")
        }
        0
    } catch (e: CliError) {
        System.err.println("Fehler: ${e.message}")
        1
    } catch (e: Exception) {
        System.err.println("Fehler: ${friendlyError(e)}")
        1
    }

    private fun user(auth: Auth) {
        println("Anmeldung für die Weboberfläche")
        val user = ask("Benutzername", auth.user.ifEmpty { "admin" })
        while (true) {
            val password = secret("Passwort (mindestens 8 Zeichen)")
            if (password.length < 8) {
                println("Zu kurz, bitte mindestens 8 Zeichen.")
                continue
            }
            if (secret("Passwort wiederholen") != password) {
                println("Die beiden Eingaben sind verschieden, bitte noch einmal.")
                continue
            }
            auth.setUp(user, password)
            println("Gespeichert: Benutzer „$user“.")
            return
        }
    }

    private fun port(config: Config, value: String?) {
        val text = value ?: ask("Port der Weboberfläche", config.port.toString())
        val port = text.toIntOrNull()?.takeIf { it in 1024..65535 } ?: throw CliError("Port muss eine Zahl von 1024 bis 65535 sein.")
        config.port = port
        println("Gespeichert: Port $port.")
    }

    private fun provider(core: Core) {
        println("Anbieter eintragen")
        println("  1 = Xtream Codes (Server, Benutzer, Passwort)")
        println("  2 = M3U-Liste (eine Adresse)")
        val type = when (ask("Art", "1")) {
            "1" -> SourceType.XTREAM
            "2" -> SourceType.M3U
            else -> throw CliError("Bitte 1 oder 2 wählen.")
        }
        val name = ask("Name", "Anbieter")
        val account = if (type == SourceType.XTREAM) {
            val server = ask("Server-Adresse (z. B. http://anbieter.example:8080)").ifEmpty { throw CliError("Server-Adresse fehlt.") }
            val user = ask("Benutzername").ifEmpty { throw CliError("Benutzername fehlt.") }
            val password = secret("Passwort").ifEmpty { throw CliError("Passwort fehlt.") }
            Account(UUID.randomUUID().toString(), name, type, server = server, username = user, password = password)
        } else {
            // Die Adresse enthält meist Zugangsdaten, deshalb wie ein Passwort lesen
            val url = secret("M3U-Adresse").trim().ifEmpty { throw CliError("Adresse fehlt.") }
            Account(UUID.randomUUID().toString(), name, type, m3uUrl = url)
        }
        println("Prüfe den Zugang beim Anbieter …")
        core.saveAccount(account)
        println("Gespeichert und aktiv: „$name“.")
    }

    private fun listProviders(core: Core) {
        val list = core.accounts()
        if (list.isEmpty()) {
            println("Noch kein Anbieter eingetragen.")
            return
        }
        list.forEach { a ->
            val where = if (a.type == SourceType.XTREAM) host(a.server) else host(a.m3uUrl)
            println("- ${a.name} (${if (a.type == SourceType.XTREAM) "Xtream" else "M3U"}, $where)")
        }
    }

    /** Nur der Rechnername, nie Pfad oder Zugangsdaten. */
    private fun host(address: String) = runCatching { java.net.URI(address.trim()).host }.getOrNull() ?: "?"

    private fun status(auth: Auth, core: Core, config: Config, dir: File) {
        println("Klar TV Server $appVersion")
        println("Daten:       $dir")
        println("Port:        ${config.port}")
        println("Anmeldung:   ${if (auth.isSetUp) "eingerichtet (Benutzer „${auth.user}“)" else "fehlt – klartv-server benutzer"}")
        println("Anbieter:    ${core.accounts().size.takeIf { it > 0 }?.toString() ?: "keiner – klartv-server anbieter"}")
    }

    /** Lädt das neueste Paket [suffix] nach [target] und prüft die Signatur. Gibt den Pfad aus, oder nichts, wenn aktuell. */
    private fun downloadUpdate(suffix: String, target: File) {
        val r = Updater.latest(suffix) ?: throw CliError("Keine Version mit $suffix gefunden.")
        if (!Updater.newer(r.version, appVersion)) {
            System.err.println("Aktuell: $appVersion")
            return
        }
        System.err.println("Neue Version ${r.version}, lade und prüfe die Signatur …")
        println(Updater.download(r, target).absolutePath)
    }
}
