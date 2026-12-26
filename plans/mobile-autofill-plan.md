# Notiq mobile: Android Autofill plan

Tareekh: 26 December 2026. Status: **Sirf plan. Koi code nahi likha gaya. Aapki haan ke baad hi banega.**

Ye [mobile-vault-plan.md](mobile-vault-plan.md) ke "Autofill nahi" wale faisle ko badalta hai. Baaki faisle wahi: phone vault me kuch add, edit ya delete nahi karta, aur Drive par kuch nahi likhta.

## 1. Kya banega

Kisi website ya app ke login box par "Notiq se bharo" dikhega. Tap, fingerprint, entry chuno, username aur password bhar jayega.

| Version 1 me hai | Nahi hai |
|---|---|
| Login fill (username, password) | Naya login save ya update karna |
| Browser me website match | Passkeys |
| Kisi bhi app me haath se search karke fill | Cards, address, OTP fill |
| Fingerprint aur master password se unlock | Keyboard ke andar suggestions, Chrome compatibility mode |

## 2. Kaise chalega

1. Android hamari `AutofillService` (Kotlin) ko screen ka dhaancha deta hai: fields, app ka package, aur browser ho to web domain.
2. Service **koi vault data nahi padhti**. Wo sirf ek "Unlock Notiq" suggestion lautati hai (`setAuthentication`). Entry ka naam ya username bhi nahi.
3. Tap par ek chhoti native Android screen khulti hai (web view nahi). Fingerprint ya master password.
4. Rust (`mobile/core`) vault kholta hai aur match hone wali entries deta hai. Secret values list me nahi hoti.
5. User ek entry tap karta hai. Sirf usi entry ka username aur password Android ko jata hai.
6. Screen band hote hi vault phir lock aur key memory se saaf.

Har fill par unlock maangega. Version 1 me khula session yaad nahi rakhenge.

## 3. Security sawaal

| Sawaal | Jawab |
|---|---|
| Kaun istemal karega? | Sirf owner, apne phone par. Koi server ya account nahi. |
| Kaunsa data padhta/likhta hai? | Login entries padhta hai. Vault me kuch nahi likhta. Sirf galat-password ki ginti (jo aaj bhi likhi jati hai). |
| ID badalkar doosre ka data? | Doosra user nahi hai. Yahan khatra ye hai ki **koi doosri app ya website** galat login maang le. |
| User kya set kar sakta hai? | Autofill chalu/band (Android settings se). Matching ke niyam nahi. |
| Kya input aata hai? | Doosri app ka screen dhaancha: package name, web domain, field hints. **Sab par bharosa nahi.** Lambai aur ginti ki seema. |
| 10,000 baar kya dohraya ja sakta hai? | Fill request (sasti, kuch nahi kholti) aur password andaza (maujooda throttle lagega). |
| Paisa, email, SMS, paid API? | Nahi. |
| Files, URL, HTML, AI? | Entry ke URL aur web domain sirf host compare karne ke liye. Koi page load nahi, koi network call nahi. |
| Logs me kya? | Sirf error codes. Password, username, entry naam, domain, package kabhi nahi. |
| Beech me fail ho to? | Kuch nahi bharta. Android ko khaali jawab; vault lock. |

## 4. Khatre aur unki rok

| Khatra | Rok |
|---|---|
| Nakli app apne andar `google.com` bata kar password maange | Web domain **sirf allowlist wale browser** se maana jayega: package name **aur** signing certificate ka SHA-256 dono match hon. Baaki har app "app" hai, uska domain andekha. |
| App ke naam par apne aap galat entry | Apps ke liye koi auto-match nahi. User khud search karke chunta hai, aur screen par app ka naam, package aur chetavani dikhti hai. |
| Milta-julta domain (`paypa1.com`, `evil.co.in`) | Desktop wale hi niyam (`src/lib/publicSuffix.ts` ka `siteMatches`): subdomain sirf neeche ki taraf, public suffix match nahi, IP aur `localhost` sirf exact. |
| HTTP page par password | `http` par auto-match nahi (Android 9 se scheme milta hai). Usse purane Android par browser wala match band, sirf haath se chunna. |
| Page ke andar doosri website ka iframe | Sirf us field ke domain se match, aur sirf usi domain wali fields bharti hain. |
| Bina pooche fill | Har fill par unlock aur entry par tap. Ek entry ho tab bhi. |
| Screenshot, overlay | Unlock screen par `FLAG_SECURE`; dhaki hui screen ke tap andekhe (`filterTouchesWhenObscured`). |
| Koi aur app hamari screen khole | Activity `exported=false`; service par `BIND_AUTOFILL_SERVICE` permission. |
| Purana intent dobara chale | Har request ka apna ek baar wala ID; `PendingIntent` sirf hamari activity par. |
| Password andaza | Wahi `VaultApp::unlock` aur wahi `Attempts` ginti, jo app me hai. |
| Do jagah se ek saath file likhna (app aur autofill) | Rust me ek hi lock; autofill raasta offline copy sirf padhta hai, refresh nahi karta. |

## 5. Tests

Server aur doosra user nahi hai, isliye un teen tests ki jagah: **galat app ko mana**, **locked haalat me kuch nahi**, **extra ya jhooti input andekhi**.

1. Unlock se pehle `FillResponse` me koi username, password ya entry naam na ho.
2. Allowlist se bahar ki app web domain bheje to auto-match khaali.
3. Sahi package par galat certificate wala browser: mana.
4. Matching: desktop ke `siteMatches` wale test cases Rust me bhi wahi nateeja dein (dono ek hi JSON case file padhen).
5. `http` page, doosre domain ka iframe, `co.uk`, IP: koi galat match nahi.
6. Bahut lambi ya toot-phoot wali screen structure: crash nahi, kuch nahi bharta.
7. Galat master password par app wali hi delay, aur ginti dono jagah saanjhi.
8. Fill ke baad vault locked; likhne wali koi network request nahi (service me network code hi nahi).
9. Release APK: logcat me password, username, domain ya package nahi.
10. Desktop aur mobile ke maujooda tests pass.

## 6. Android ke niyam (docs se, 26 December 2026)

- Autofill Android 8 (API 26) se hai; app `minSdk 24` hai, to 8 se neeche feature chhupa rahega.
- Manifest me `<service>` + `BIND_AUTOFILL_SERVICE` + `android.service.autofill.AutofillService` intent filter. User ko settings me Notiq chunna padta hai.
- Har `onFillRequest` ka jawab `onSuccess` ya `onFailure` se dena zaroori.
- Chrome 137 se compatibility mode band. Chrome me user ko "Autofill using another service" chalu karna padega; app me us setting tak le jaane ka button denge.
- Docs apps ke liye Digital Asset Links se verify karne ko kehte hain. Uske liye network chahiye, isliye version 1 me nahi; apps me sirf haath se chunna.

Docs: [Build autofill services](https://developer.android.com/identity/autofill/autofill-services), [AutofillService](https://developer.android.com/reference/android/service/autofill/AutofillService).

## 7. Phases

| Step | Kaam | Aage kab badhein |
|---|---|---|
| 0 | Chhota test: khaali service + native screen se Rust (JNI) call, app band hone par bhi | POCO phone par Chrome aur ek app me suggestion dikhe aur test text bhare |
| 1 | Matching Rust me, saanjhi test cases ke saath | Tests 4, 5 pass |
| 2 | Unlock screen, entry list, fill | Tests 1, 7, 8 |
| 3 | Browser allowlist (certificate ke saath), app wali chetavani, settings button | Tests 2, 3, 6 |
| 4 | Security review, signed release, phone par jaanch | Critical/High khatam, test 9, 10 |

Step 0 sabse zaroori hai: abhi Rust sirf Tauri ki screen ke through chalta hai. Service se seedha chalana pehli baar hoga. Fail hua to plan dobara dekhenge.

## 8. Code kahan badlega

- `mobile/app/src-tauri/gen/android/.../`: naya `AutofillService`, unlock activity, `res/xml/autofill_service.xml`, manifest. Fingerprint ke liye `FingerprintPlugin.kt` ka Keystore hissa saanjha hoga.
- `mobile/core`: matching aur "is host ki logins" wala function.
- `mobile/app/src-tauri/src`: JNI functions.

## 9. Aapse faisle

1. Apps me fill: haath se chunna (mera sujhav), ya version 1 me sirf browser?
2. Fingerprint band ho to master password autofill screen par type karne dein (mera sujhav), ya pehle app kholne ko kahein?
3. Shuru me kaunse browser chahiye? Mera sujhav: Chrome, Firefox, Brave, Edge.

## 10. Step 0 ke nateeje (26 December 2026)

Phone: POCO (Xiaomi), test install `com.trexolab.notiq.vault.test`, debug build.

- Chrome me "Unlock Notiq" dikha aur test username, password bhar gaye.
- App recent apps se band karne ke baad bhi autofill screen se Rust core chala (user ne pushti ki).
- eSimplified (Flutter) par bhi fill chala (user ne pushti ki). **Step 0 poora.**
- Test app me Google Drive sign-in nahi hota (alag package name). Asli vault wale test ke liye Step 2 me iska hal chahiye.
- Flutter app (eSimplified) apne box ke baare me kuch nahi batati aur ek baar me ek box bhejti hai. Aise focused box par bhi "Unlock Notiq" dikhega, aur user chunega ki username bharna hai ya password. Is wajah se aisi apps ke search box par bhi ye dikh sakta hai.
- wiredMessage (native app) me fill chala.

## 11. Step 2 ke nateeje (26 December 2026)

- Test app ke liye Google Cloud me alag Android OAuth client bana, to asli vault test app me aaya.
- Chrome me autofill chala (user ne pushti ki). Abhi koi site matching nahi: saare logins dikhte hain, user chunta hai.
- Alag se jaanchna baaki: Tests 1, 7, 8 (unlock se pehle kuch na dikhe, galat password ki saanjhi delay, fill ke baad lock). Fingerprint unlock ki pushti bhi baaki.
- Release build me service band hai (`autofill_ready`), Step 4 ke review tak.

## 12. Step 3 ke nateeje (26 December 2026)

- Chrome me saved site par sirf uske logins aaye (user ne pushti ki).
- Alag se jaanchna baaki: Firefox, bina saved login wali site, Settings ki autofill row. Brave aur Edge phone me nahi hain.
- Kotlin rules ke tests: `gradlew testUniversalDebugUnitTest` (browser certificate, doosri site ka frame).

## 13. Step 4: security review (26 December 2026)

Review usi ne kiya jisne code likha (alag reviewer nahi). Critical ya High koi nahi mila.

| Mila | Darja | Hal |
|---|---|---|
| Android 12+ par doosri app ki window autofill screen ke ek hisse par baith sakti thi (`filterTouchesWhenObscured` poori dhaki jagah hi rokta hai) | Low | `setHideOverlayWindows(true)` |
| Kisi app ka toota screen dhaancha service (aur Notiq ka process) gira sakta tha | Low | Padhne me error ho to kuch nahi dikhate |

Iske baad release build me autofill chalu kiya. Release APK (unsigned) me jaancha: service chalu, `debuggable` nahi, JNI functions aur `Core` class maujood. Autofill code me koi logging line nahi.

Bache hue jokhim:

- Iframe ka domain browser jo batata hai, usi par bharosa hai.
- Public suffix table desktop wali chuni hui list hai, poori nahi.
- "Show all logins" se user kisi bhi site par koi bhi login bhar sakta hai; chetavani dikhti hai.
- `cargo audit` me sirf warnings (jaise `chrono` unmaintained), is feature se pehle ke.

Baaki: signed release phone par (test 9), Tests 1, 7, 8 ki phone par pushti.
