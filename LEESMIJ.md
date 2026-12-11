# MijnBank: eigen Android-app met je bankrekening (gratis via Enable Banking)

## Wat je nodig hebt
- Android Studio (https://developer.android.com/studio)
- Een GitHub-account (https://github.com)
- Je Android-telefoon met USB-foutopsporing aan
- Inloggegevens van je bank

## Stap 1: Terugstuurpagina op GitHub Pages
1. Ga naar https://github.com/new
2. Repository name: `mijnbank-callback`, kies **Public**, klik **Create repository**.
3. Klik **uploading an existing file** en upload `callback-pagina/index.html` uit dit project. Klik **Commit changes**.
4. Ga naar **Settings > Pages**. Bij **Source**: *Deploy from a branch*, branch **main**, map **/ (root)**, klik **Save**.
5. Na 1 à 2 minuten staat je pagina op:
   `https://curbi6969.github.io/Rabobank-callback/`
   Open die in je browser om te checken dat hij werkt.

## Stap 2: Enable Banking
1. Ga naar https://enablebanking.com/sign-in/ en maak een account aan met je e-mail. Volg de link in de mail.
2. Ga naar https://enablebanking.com/cp/applications en klik op het registreren van een nieuwe applicatie.
3. Vul in:
   - Environment: **Production**
   - Application name: `MijnBank`
   - Allowed redirect URLs: `https://curbi6969.github.io/Rabobank-callback/` (precies zo, met / aan het eind)
   - Description: `Persoonlijk gebruik`
   - Privacy URL en Terms URL: dezelfde GitHub Pages-URL (wordt in restricted mode niet gecontroleerd)
   - E-mail: je eigen
   - Sleutel: laat de browser de sleutel genereren.
4. Na registreren downloadt je browser een bestand `<App-ID>.pem`. De bestandsnaam (zonder .pem) is je **App ID**. Bewaar het bestand goed.
5. De applicatie staat nu op **Inactive**. Klik **Activate by linking accounts**, kies Nederland en je bank, accepteer de voorwaarden en log in bij je bank.
6. Status wordt **Active** (restricted mode). Gratis, alleen voor je eigen gekoppelde rekeningen.

## Stap 3: Project klaarzetten
1. Pak deze zip uit en open de map `MijnBank` in Android Studio (**File > Open**).
2. Hernoem je `.pem` naar `private.pem` en zet hem in `app/src/main/assets/`.
3. Open `app/src/main/java/nl/beau/mijnbank/Config.kt` en vul in:
   - `APP_ID` = je App ID
   - `REDIRECT_URL` = je GitHub Pages-URL (exact gelijk aan stap 2)
4. Laat Android Studio de Gradle-sync doen. Stelt hij een upgrade voor van Gradle of de Android Gradle Plugin, dan mag je die accepteren.
5. Krijg je de melding over PKCS#1? Zet de sleutel om:
   `openssl pkcs8 -topk8 -nocrypt -in oud.pem -out private.pem`

## Stap 4: Op je telefoon zetten
1. Telefoon: **Instellingen > Over de telefoon**, tik 7x op **Buildnummer**.
2. **Ontwikkelaarsopties > USB-foutopsporing** aan.
3. Sluit aan via USB, kies je toestel bovenin Android Studio en klik op **Run** (groene driehoek).

## Stap 5: In de app
1. Tik **Bank koppelen**, zoek je bank en tik erop.
2. Log in bij je bank in het browservenster dat opent.
3. Je komt op de GitHub-pagina. Opent de app niet vanzelf, tik dan **Terug naar MijnBank**.
4. Je ziet je saldo en de transacties van de afgelopen 90 dagen. **Vernieuwen** haalt nieuwe op.

## Goed om te weten
- Je toestemming verloopt na de termijn van je bank (meestal 90 tot 180 dagen). Tik dan **Ontkoppelen** en koppel opnieuw.
- `private.pem` staat in `.gitignore`. Zet dit project nooit met sleutel online.
- Banken beperken hoe vaak je zonder jezelf opnieuw in te loggen mag ophalen (vaak 4x per dag). Niet blijven spammen op Vernieuwen.
