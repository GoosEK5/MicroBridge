# Що нового

## 4.0.1 — «Бублик»

Завершальне оновлення: MicBridge готовий і далі працює без оновлень.

- Програма для ПК тепер на .NET 10, який Microsoft підтримує до листопада 2028 (.NET 8 перестав отримувати виправлення в листопаді 2026)
- Нова відповідь у «Допомозі»: «Немає спільного Wi‑Fi»
- Якщо ПК не зміг сам завантажити ADB, він підкаже, як зробити це вручну

### English

The finishing update: MicBridge is done and keeps working without updates.

- The PC app now runs on .NET 10, supported by Microsoft until November 2028 (.NET 8 stopped getting fixes in November 2026)
- A new answer in Help: “No shared Wi‑Fi”
- If the PC can't download ADB by itself, it explains how to do it by hand

## 4.0.0 — «Бублик»

Велике оновлення: кращий звук, простіше підключення кабелем і Різдвяна тема з Артуром. Тут усе, що перевіряли в бетах 3.9.0 і 3.9.1, і ще трохи.

**Звук**
- **Якісніший звук по Wi‑Fi.** Стиснення Opus тепер працює в найкращому режимі й на 96 кбіт/с замість 64
- **«Голос ближче»** (ПК → «Звук», увімкнено одразу). Вирівнює гучність, м'яко стискає гучні склади, додає розбірливості й прибирає «бубнявість»: голос звучить рівно й близько
- **Сила шумозаглушення.** Повзунок замість простого «увімкнено»: якщо голос звучить «під водою», зменш його
- **Без подвійного шумозаглушення.** Поки шум прибирає ПК, телефон своє вимикає, і голос не стає тонким і «далеким»

**Підключення**
- **Майстер підключення кабелем.** У «Комп'ютерах» → «USB-кабель» три кроки з галочками й кнопками, які відкривають потрібні екрани налаштувань. Підказки підлаштовані під марку телефона, зокрема Motorola й Xiaomi
- **ПК сам завантажує ADB,** щойно під'єднати кабелем телефон з увімкненим налагодженням по USB
- **«Ще не сполучено».** Смужка рівня лишається порожньою, поки звук не дійшов до ПК. Якщо поруч є ПК з MicBridge, з яким телефон ще не сполучений, з'являється картка з кнопкою «Сполучити»
- **«Допомога» з картинками.** У відповідях про кабель і плитку в шторці є знімки справжніх телефонів, Motorola і POCO. Пояснено й страшне попередження Xiaomi «Загроза»

**Дзвінки й екран**
- **Після дзвінка звук повертається надійніше.** Деякі телефони після розмови лишалися в «режимі дзвінка», і MicBridge чекав, доки його увімкнуть руками. Якщо телефон усе ж не помітить, що розмова скінчилась, у сповіщенні є кнопка «Дзвінок закінчився»
- **«Після дзвінка вмикати звук сам».** Новий перемикач: вимкни його, якщо хочеш після дзвінка вмикати мікрофон руками
- **Чорний екран** тримає телефон увімкненим не довше 10 хвилин. Далі екран гасне сам, а звук іде далі

**Вигляд**
- **Різдвяна тема стала сценою.** На головному екрані зимова ніч з будиночком на пагорбі, в інших розділах ти всередині: камін, ялинка з вогниками, вікно в ту саму ніч і Артур з чашкою какао на килимку. Кольори спокійніші, сніг падає рівно
- **Артур — маскот MicBridge.** Слоника намалював автор програми
- **«Вимкнути анімації».** Перемикач на телефоні внизу екрана «Тема», на ПК внизу сторінки «Вигляд»
- Різдвяна сцена малює нерухоме один раз, а щокадру лише те, що рухається: менше роботи процесору й батареї
- Текст на кнопках трохи зменшується, якщо не влазить

### English

A big update: better sound, easier cable setup and a Christmas theme with Arthur. Everything tested in betas 3.9.0 and 3.9.1, plus a bit more.

**Sound**
- **Better sound over Wi‑Fi.** Opus now runs at its best setting and at 96 kbit/s instead of 64
- **“Voice closer”** (PC → Sound, on from the start). Evens out the volume, gently tames loud syllables, adds clarity and removes the boominess: the voice sounds steady and close
- **Noise suppression strength.** A slider instead of a plain on switch: if the voice sounds “underwater”, turn it down
- **No double noise suppression.** While the PC removes the noise, the phone switches its own off, so the voice doesn't turn thin and “far away”

**Connection**
- **Cable setup wizard.** In Computers → USB cable: three steps with ticks and buttons that open the right settings screens. Hints match the phone's maker, Motorola and Xiaomi included
- **The PC downloads ADB by itself** as soon as a phone with USB debugging on is plugged in
- **“Not paired yet”.** The level stays empty until the sound reaches the PC. If a MicBridge PC this phone isn't paired with is nearby, a card offers “Pair”
- **Help with pictures.** The answers about the cable and the quick-settings tile show screens of real phones, a Motorola and a POCO. Xiaomi's scary “Threat” warning is explained too

**Calls and screen**
- **The sound comes back after a call more reliably.** Some phones stayed in “call mode” after the call, and MicBridge waited to be switched on by hand. If a phone still misses the end of a call, the notification has a “Call is over” button
- **“Turn the sound back on after a call”.** A new switch: turn it off to switch the microphone on by hand after a call
- **The black screen** keeps the phone awake for 10 minutes at most. Then the screen turns off by itself and the sound goes on

**Look**
- **The Christmas theme is a scene.** A winter night with a little house on the hill on the main screen; everywhere else you are inside: a fireplace, a tree with lights, a window onto the same night and Arthur with a mug of cocoa on the rug. Calmer colours, smooth snow
- **Arthur is the MicBridge mascot.** The little elephant was drawn by MicBridge's author
- **“Turn off animations”.** A switch at the bottom of the Theme screen on the phone and of the Look page on the PC
- The Christmas scene draws what stands still once and only redraws what moves: less work for the processor and the battery
- Button labels shrink a little when they don't fit

## 3.9.1 — «Бублик», бета

Друга бета перед 4.0. Як і 3.9.0, програми її самі не пропонують: її ставлять вручну з цієї сторінки.

- **Різдвяна тема стала сценою.** На головному екрані зимова ніч з будиночком на пагорбі. В інших розділах ти всередині будиночка: камін, ялинка з вогниками, вікно в ту саму ніч і Артур на килимку. Коли переходиш, ніч наближається до вікна будиночка й відкривається кімната
- **Артур — маскот MicBridge.** Слоника намалював автор програми. Вогонь у каміні мерехтить, вогники на ялинці переливаються, за вікном падає сніг, а Артур інколи кліпає
- **Спокійніші кольори Різдвяної теми** замість яскравої м'яти й жовтого, а сніг падає рівно, без ривків
- **«Вимкнути анімації».** Новий перемикач на телефоні внизу екрана «Тема», на ПК внизу сторінки «Вигляд». З ним переходи, сніг і вогонь завмирають
- **Допомога з картинками.** У відповідях про USB-кабель і плитку в шторці тепер є знімки справжнього телефона, і на телефоні, і на ПК. Відкрите питання саме прокручується, щоб відповідь було видно
- Майстер підключення кабелем знає, що на Motorola «Номер складання» лежить в «Ідентифікаторах пристрою»

### English

The second beta before 4.0. Like 3.9.0, the apps never offer it: install it by hand from this page.

- **The Christmas theme is now a scene.** The main screen shows a winter night with a little house on the hill. Everywhere else you are inside that house: a fireplace, a tree with lights, a window onto the same night and Arthur on the rug. Moving between them, the night zooms into the house's window and the room opens up
- **Arthur is the MicBridge mascot.** The little elephant was drawn by MicBridge's author. The fire flickers, the tree lights twinkle, it snows outside and Arthur blinks now and then
- **Calmer Christmas colours** instead of bright mint and yellow, and the snow falls smoothly
- **“Turn off animations”.** A new switch at the bottom of the Theme screen on the phone and of the Look page on the PC. With it on, transitions, snow and the fire stand still
- **Help with pictures.** The answers about the USB cable and the quick-settings tile now show a real phone's screens, on the phone and on the PC. An opened question scrolls itself into view
- The cable setup wizard knows that Motorola keeps “Build number” under “Device identifiers”

## 3.9.0 — «Бублик», бета

Бета-версія для перевірки на справжніх телефонах перед 4.0. Програми самі її не пропонують: її ставлять вручну з цієї сторінки. Коли вийде 4.0, обидві програми запропонують оновитися як завжди.

- **Майстер підключення кабелем.** У «Комп'ютерах» → «USB-кабель» три кроки з галочками й кнопками, які відкривають потрібні екрани налаштувань. Підказки підлаштовані під марку телефона
- **ПК сам завантажує ADB,** щойно під'єднати кабелем телефон з увімкненим налагодженням по USB
- **«Ще не сполучено».** Смужка рівня лишається порожньою, поки звук не дійшов до ПК. Якщо поруч є ПК з MicBridge, з яким телефон ще не сполучений, з'являється картка з кнопкою «Сполучити»
- Текст на кнопках трохи зменшується, якщо не влазить

### English

A beta for testing on real phones before 4.0. The apps never offer it: install it by hand from this page. When 4.0 is out, both apps offer the update as usual.

- **Cable setup wizard.** In Computers → USB cable: three steps with ticks and buttons that open the right settings screens. Hints match the phone's maker
- **The PC downloads ADB by itself** as soon as a phone with USB debugging on is plugged in
- **“Not paired yet”.** The level stays empty until the sound reaches the PC. If a MicBridge PC this phone isn't paired with is nearby, a card offers “Pair”
- Button labels shrink a little when they don't fit

## 3.0.2 — «Сирник»

- **Власний ключ підпису.** Застосунок для телефона тепер підписано приватним ключем, а не спільним, що лежав у репозиторії відкрито. Оновлення ставиться як завжди, перевстановлювати нічого не треба. Після нього підроблена версія, підписана старим ключем, уже не стане поверх MicBridge
- **MicBridge — вільна програма за ліцензією GNU GPL 3.0.** Рядок про це з'явився внизу налаштувань на телефоні й у «Про програму» на ПК, разом із посиланням на текст ліцензії
- Підказка про ADB тепер називає кнопку так само, як вона підписана: «Завантажити ADB»
- Новий README з картинками й коротшими розділами

### English

- **Its own signing key.** The phone app is now signed with a private key instead of the shared one that sat in the repository in the open. The update installs as usual, no reinstall needed. After it, a fake version signed with the old key can no longer install over MicBridge
- **MicBridge is free software under the GNU GPL 3.0.** A line about it now sits at the bottom of the phone's settings and in “About” on the PC, with a link to the licence text
- The ADB hint now names the button exactly as it's labelled: “Download ADB”
- A new README with pictures and shorter sections

## 3.0.1 — «Сирник»

- **Бурштин із Trebuchet MS.** На ПК цим шрифтом тепер написані й логотип, і цифри на панелі (заряд, буфер, втрати). На телефон Trebuchet MS вбудувати не можна — це платний шрифт Microsoft, — тож там Бурштин отримав безкоштовний шрифт Ubuntu, близький за характером; ним же намальовані й цифри
- Переклад доведено до кінця: на ПК підказки й статуси (VB-Cable, брандмауер, ADB, помилки звуку, «Ctrl+Alt+M зайнята», напис «підключено») тепер змінюють мову разом з усім іншим, а не лишаються тією, якою їх написали
- Сповіщення на телефоні відразу переписується новою мовою
- Опис оновлення в програмі показується мовою програми
- Перед кожним випуском автоматична перевірка відкриває всі екрани телефона англійською, іспанською й китайською, а всі сторінки ПК — англійською, і шукає неперекладений текст

### English

- **Amber with Trebuchet MS.** On the PC the logo and the readouts (battery, buffer, losses) now use it too. Trebuchet MS can't be built into the phone app — it's a paid Microsoft font — so on the phone Amber gets the free Ubuntu font, close in character; the readouts use it as well
- Translation finished: on the PC, hints and statuses (VB-Cable, firewall, ADB, sound errors, “Ctrl+Alt+M is taken”, the “connected” notice) now switch language with everything else instead of staying in the one they were written in
- The phone's notification is rewritten in the new language right away
- Update notes in the app show in the app's language
- Before every release an automatic check opens every phone screen in English, Spanish and Chinese and every PC page in English, looking for untranslated text

## 3.0.0 — «Сирник»

Новий звуковий двигун і чотири мови.

- **Стиснення Opus через Wi‑Fi.** Трафіку майже вшестеро менше (≈177 кбіт/с замість ≈1 Мбіт/с), тож звук стабільніший на слабкому Wi‑Fi й через роздачу інтернету з іншого телефона. Кадри, як і раніше, по 10 мс — затримка майже та сама. Кожен пакет несе ще й попередній кадр, тож одна загублена порція відновлюється точно, а довші пропуски м'яко заповнює сам Opus
- Через USB звук і далі йде без стиснення: там трафік не важливий, а звук найчистіший
- Програми самі домовляються: якщо телефон чи ПК ще на 2.x, звук іде, як раніше
- **Мови: українська, English, Español, 中文.** Мова береться із системи, змінюється в «Вигляді» й за бажанням одразу на обох пристроях (те саме питання й «Запам'ятати вибір», що й для теми). На Android 13+ мову MicBridge видно й у системних налаштуваннях програми
- Усі тексти, назви тем, допомога, сповіщення й плитка в шторці перекладені; на ПК мова змінюється відразу, без перезапуску
- Назви версій і позначка «Створено з допомогою Claude (Anthropic)» лишаються українськими
- README тепер є й англійською

### English

A new sound engine and four languages.

- **Opus compression over Wi‑Fi.** Almost six times less traffic (≈177 kbit/s instead of ≈1 Mbit/s), so the sound holds up better on weak Wi‑Fi and over a phone's hotspot. Frames are still 10 ms, so the latency is about the same. Every packet also carries the previous frame: a single lost packet is rebuilt exactly, and longer gaps are smoothed over by Opus itself
- Over USB the sound stays uncompressed: traffic doesn't matter there and the sound is the cleanest
- The apps agree on it by themselves: if the phone or the PC is still on 2.x, sound goes the old way
- **Languages: Українська, English, Español, 中文.** Taken from the system, changeable in Look and, if you like, on both devices at once (the same question and “Remember my choice” as for the theme). On Android 13+ MicBridge's language also shows up in the system app settings
- Every text, theme name, help answer, notification and the Quick Settings tile is translated; on the PC the language switches instantly, no restart
- Version names and the «Створено з допомогою Claude (Anthropic)» note stay in Ukrainian
- The README is now in English too

## 2.5.2 — «Вареник»

- ПК: кольорова точка стану біля іконки телефона в боковому меню більше не обрізана
- ПК: у вузькому вікні кнопка мікрофона під меню показується цілою й по центру

## 2.5.1 — «Вареник»

- ПК: розділи бічного меню (і вкладки в темі «Олива») знову перемикаються кліком. Помилка з'явилась ще у 2.0: пункти меню не могли отримати фокус, і Windows ігнорувала по них кліки. Тепер автоматична перевірка перед кожним випуском сама клікає по всіх розділах у різних темах

## 2.5.0 — «Вареник»

Анімації й оновлена «Прозора».

- Легкі анімації в трьох групах тем. Основні (Темна, Світла, Індиго, Прозора) — плавні: колір і напис перетікають, при з'єднанні від кнопки йде м'яка хвиля, кільце світлішає від голосу, вкладки з'являються з легким зсувом, кнопка пружинить. Тематичні: у Різдвяній — сніжинки, гірлянда, що світиться від голосу, кнопка гойдається, як дзвіночок; у Літі — кола на воді, промені сонця ростуть від голосу, кнопка пружно сплющується. Старі рухаються, як у свою епоху: Семірка — відблиск скла й бігуча смужка, Бурштин — напис друкується з курсором і пробігає рядок розгортки, Олива — без переходів і з подвійним блиманням, Сапфір — сповіщення «підключено» знизу, Кубічна — квадратні частинки й смужка з блоків
- Кожна анімація коротка й грає лише в момент події, тож батарею й процесор майже не навантажує. Якщо в системі вимкнено анімації (на телефоні «Прибрати анімацію», у Windows «Ефекти анімації»), MicBridge теж стоїть нерухомо
- «Прозора» в дусі Apple: м'якший синьо-фіолетовий фон із теплим сяйвом, скло, освітлене згори, зі світлою кромкою, плаваюче меню-капсула на телефоні й плаваюча бічна панель на ПК; кнопки на ПК тепер справжні капсули. Постійні «дихаючі» кільця прибрано — менше роботи для телефона
- Теми перейменовано: «Сімка» тепер «Семірка», «Піксель» — «Кубічна»
- У «Допомозі» з'явилось «Як вимкнути анімації»

## 2.4.0 — «Вареник»

Перевірка на помилки й легша робота для телефона та ПК.

- Телефон менше гріється й довше тримає батарею: чорний екран більше нічого не малює під собою, фони «Прозора» й «Різдвяна» оновлюються рідше, рівень голосу рахується лише тоді, коли екран увімкнений, а пошук ПК під час з'єднання йде втричі рідше
- Шифрування звуку більше не створює новий шифр на кожен пакет — менше роботи процесору й пам'яті
- ПК: коли вікно згорнуте чи сховане в трей, індикатор рівня й анімовані фони майже не працюють; фони «Прозора» й «Різдвяна» малюються з постійною низькою частотою; перевірка USB-кабелю сповільнюється, коли телефон не підключений
- Виправлено: після перепідключення на ПК міг лишатися напис «Дзвінок» чи «Телефон вимкнув звук» від попереднього з'єднання
- Виправлено: на деяких телефонах сама програма могла сприйматися як дзвінок і ставити мікрофон на паузу

## 2.3.0 — «Вареник»

- Пауза на час дзвінка: поки телефон дзвонить і поки триває розмова (звичайна чи в Telegram), MicBridge відпускає мікрофон і надсилає на ПК тишу. Мелодію й розмову в Discord не чути, а MicBridge ніколи не забирає мікрофон у дзвінка. Телефон, плитка й ПК пишуть «Дзвінок — мікрофон на паузі»; після дзвінка звук повертається сам. Нових дозволів не треба
- Попередження, коли мікрофон зник: якщо телефон несподівано відключився (зник Wi‑Fi, сіла батарея, висмикнули кабель), ПК показує сповіщення зі звуком Windows, а телефон двічі вібрує; коли зв'язок повертається — коротке сповіщення й одна вібрація. Вимикається в налаштуваннях (ПК: Програма, телефон: Зв'язок)

## 2.2.0 — «Вареник»

- Звук не рветься на слабкому Wi‑Fi: кожен пакет несе ще й стислу копію попереднього, тож ПК сам відновлює загублені шматки без додаткової затримки (на головній видно «відновлено N»). Працює, коли обидві програми оновлені
- Плитка «MicBridge» у шторці телефона: один дотик вмикає мікрофон для останнього ПК, ще один — вимикає, довге натискання відкриває застосунок. Додати її можна в Налаштуваннях → «Плитка в шторці»

## 2.1.1 — «Вареник»

- Іконка на телефоні більше не обрізана: телефон і хвилі тепер повністю вміщаються в значок, як на ПК

## 2.1.0 — «Вареник»

- Зручне видалення. На ПК: Програма → «Видалити MicBridge» (або Параметри Windows → Програми → MicBridge) прибирає програму разом з усім, що вона встановила чи завантажила: VB-Cable, ADB, дозвіл у брандмауері, автозапуск, налаштування й тимчасові файли. На телефоні: Налаштування → «Видалити MicBridge»
- Прибрано звуки меню з теми «Бурштин»

## 2.0.0 — «Вареник»

Велике оновлення вигляду.

- Нова організація, як у сучасних месенджерах: на телефоні три вкладки (Мікрофон, Комп'ютери, Налаштування), на ПК — бічне меню з розділами
- Перший запуск пояснює все одразу: на ПК QR-код і перевірка «Комп'ютер готовий?», на телефоні — три кроки й кнопка сканування
- Допомога з відповідями на часті питання в обох програмах
- 11 тем: Темна, Світла, Різдвяна, Літо, Індиго, Прозора, Сімка, Бурштин, Олива, Сапфір і Піксель
- Тему можна змінити одразу на телефоні й на ПК — програма запитає «На обох?»
- Нова іконка
- Тема «Бурштин» клацає, як старе ігрове меню (на ПК — звуками з твоєї гри Half-Life, якщо вона є в Steam)

## 1.0.1 — «Пампушка»

- Голос більше не стає тихим і «роботизованим» після зміни налаштувань на ПК: буфер сам підлаштовується під Wi‑Fi, а обриви звуку плавні, без клацань
- Шумовий поріг більше не може «з'їсти» голос, а програма підкаже, якщо голос надто тихий чи обрізається
- Кнопка «Скинути налаштування звуку» на ПК
- USB: телефон сам визначає, який ПК на іншому кінці кабелю; зрозуміліші підказки
- «Спарювання» тепер називається «Сполучення»

## 1.0.0 — «Пампушка»

Перша велика версія MicBridge.

- Сполучення телефона з ПК через QR-код, шифрування звуку
- Розумне шумозаглушення RNNoise на ПК
- Чорний екран під час трансляції
- Спільне вимкнення звуку (Ctrl+Alt+M) і заряд батареї телефона на ПК
- VB-Cable, ADB і брандмауер налаштовуються одним натиском
- Теми: темна, світла й різдвяна
- Автооновлення обох програм
