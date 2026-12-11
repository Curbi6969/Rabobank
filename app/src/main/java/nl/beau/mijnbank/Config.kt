package nl.beau.mijnbank

object Config {
    // App ID uit het Enable Banking Control Panel.
    // Dit is ook de bestandsnaam van je gedownloade sleutel, zonder ".pem".
    const val APP_ID = "VUL-HIER-JE-APP-ID-IN"

    // Exact dezelfde URL als bij "Redirect URLs" in het Control Panel, inclusief de / aan het eind.
    const val REDIRECT_URL = "https://curbi6969.github.io/Rabobank-callback/"

    // Land van je bank
    const val COUNTRY = "NL"

    // Hoeveel dagen aan transacties ophalen
    const val HISTORY_DAYS = 90L
}
