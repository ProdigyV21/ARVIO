package com.arflix.tv.data.repository

import java.net.URLDecoder

/** What the provider gave: a login, one address with everything in it, or a portal for a MAC address. */
enum class TvListKind { LOGIN, LINK, PORTAL }

/**
 * The parts of a message from an IPTV provider ("Server: …, Username: …"), or of one address with
 * the login in it. [kind] is null when the text holds nothing to use.
 */
internal data class ProviderMessage(
    val kind: TvListKind? = null,
    val address: String = "",
    val user: String = "",
    val password: String = "",
    val mac: String = "",
    val guide: String = "",
) {
    companion object {
        private val URL = Regex("""https?://[^\s<>"'`|,;]+""", RegexOption.IGNORE_CASE)
        private val MAC = Regex("""(?<![0-9A-Fa-f:-])(?:[0-9A-Fa-f]{2}[:-]){5}[0-9A-Fa-f]{2}(?![0-9A-Fa-f:-])""")
        private val BARE_HOST = Regex("""[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?(?:\.[A-Za-z0-9-]+)+(?::\d{2,5})?(?:/\S*)?""")

        private val USER_WORDS = listOf(
            "username", "user name", "user", "login", "gebruikersnaam", "gebruiker", "benutzername", "benutzer", "nutzername",
            "nom d'utilisateur", "utilisateur", "identifiant", "usuario", "usuário", "utilizador", "nome utente", "utente",
            "użytkownik", "nazwa użytkownika", "логин", "имя пользователя", "пользователь", "kullanıcı adı", "kullanıcı",
            "اسم المستخدم", "المستخدم", "שם משתמש", "用户名", "用戶名", "使用者名稱", "帐号", "账号", "帳號",
        )
        private val PASSWORD_WORDS = listOf(
            "password", "passwort", "passcode", "pass", "pwd", "pw", "wachtwoord", "kennwort", "mot de passe", "mdp",
            "contraseña", "contrasena", "clave", "senha", "palavra-passe", "hasło", "haslo", "пароль", "şifre", "sifre", "parola",
            "كلمة المرور", "كلمة السر", "סיסמה", "סיסמא", "密码", "密碼",
        )
        private val ADDRESS_WORDS = listOf(
            "server url", "server address", "serveradres", "serveradresse", "server", "host", "hostname", "url", "dns", "portal url",
            "portal", "address", "adres", "adresse", "dirección", "direccion", "servidor", "serveur", "indirizzo", "endereço",
            "adres serwera", "serwer", "сервер", "адрес", "sunucu", "الخادم", "السيرفر", "שרת", "כתובת", "服务器", "伺服器", "地址",
        )
        private val PORT_WORDS = listOf("port", "poort", "puerto", "porta", "порт", "端口", "連接埠")

        fun read(text: String): ProviderMessage {
            val clean = stripInvisibleInputChars(text, keepSeparators = true).trim()
            if (clean.isEmpty()) return ProviderMessage()
            val urls = URL.findAll(clean).map { it.value.trimEnd('.', ')', ']', '*', '_', '!') }.toList()
            val guide = urls.firstOrNull { isGuide(it) && loginIn(it) == null }.orEmpty()
            val sources = urls.filterNot(::isGuide)
            MAC.find(clean)?.let { mac ->
                val portal = labelled(clean, ADDRESS_WORDS)?.let(::asAddress) ?: sources.firstOrNull()
                return ProviderMessage(TvListKind.PORTAL, address = portal.orEmpty(), mac = mac.value.replace('-', ':').uppercase())
            }
            urls.firstNotNullOfOrNull { url -> loginIn(url)?.let { url to it } }?.let { (url, login) ->
                return ProviderMessage(TvListKind.LOGIN, serverOf(url), login.first, login.second, guide = guide)
            }
            val user = labelled(clean, USER_WORDS)
            val password = labelled(clean, PASSWORD_WORDS)
            if (user != null && password != null) {
                val address = labelled(clean, ADDRESS_WORDS)?.let(::asAddress) ?: sources.firstOrNull().orEmpty()
                return ProviderMessage(TvListKind.LOGIN, withPort(address, labelled(clean, PORT_WORDS)), user, password, guide = guide)
            }
            val words = clean.split(Regex("""\s+"""))
            if (words.size == 3 && asAddress(words[0]) != null && words.drop(1).none { "://" in it }) {
                return ProviderMessage(TvListKind.LOGIN, asAddress(words[0]).orEmpty(), words[1], words[2])
            }
            val link = sources.firstOrNull() ?: return ProviderMessage()
            return ProviderMessage(TvListKind.LINK, address = link, guide = guide)
        }

        /** The address of the server only, for an address someone pasted with more behind it. */
        fun serverOf(url: String): String =
            url.trim().substringBefore('?').trimEnd('/')
                .removeSuffix("/get.php").removeSuffix("/player_api.php").removeSuffix("/xmltv.php").trimEnd('/')

        private fun isGuide(url: String): Boolean {
            val path = url.substringBefore('?').lowercase()
            return path.endsWith("xmltv.php") || path.endsWith(".xml") || path.endsWith(".xml.gz") || path.endsWith(".xml.xz") || "/epg" in path
        }

        private fun loginIn(url: String): Pair<String, String>? {
            val query = url.substringAfter('?', "").split('&').mapNotNull { part ->
                val name = part.substringBefore('=').lowercase()
                part.substringAfter('=', "").takeIf { it.isNotEmpty() }
                    ?.let { name to runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }
            }.toMap()
            val user = query["username"] ?: query["user"] ?: return null
            val password = query["password"] ?: query["pass"] ?: return null
            return user to password
        }

        /** The word after "[labels]:", also when it stands on the next line or between * or _ marks. */
        private fun labelled(text: String, labels: List<String>): String? {
            val names = labels.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) }
            val found = Regex("""(?<![\p{L}\p{N}/.])(?:$names)[*_ \t]*[:=：][*_\s]*([^\s*]+)""", RegexOption.IGNORE_CASE)
                .find(text)?.groupValues?.get(1)?.trim('"', '\'', '`')
            return found?.takeIf { it.isNotEmpty() }
        }

        private fun asAddress(word: String): String? = when {
            URL.matchEntire(word) != null -> word.trimEnd('/')
            BARE_HOST.matches(word) -> "http://" + word.trimEnd('/')
            else -> null
        }

        private fun withPort(address: String, port: String?): String {
            if (port == null || port.toIntOrNull() == null || address.isEmpty()) return address
            val host = address.substringAfter("://")
            return if (':' in host || '/' in host) address else "$address:$port"
        }
    }
}
