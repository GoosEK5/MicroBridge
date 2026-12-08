# Артур — маскот MicBridge

<img src="arthur.png" width="240" alt="Артур, слоник MicBridge">

Артур — маленький слоник. Цей малюнок зробив автор MicBridge (GoosEK5), і саме його використовують у програмах.
Він лежить на килимку в «будиночку» Різдвяної теми, і на телефоні, і на ПК.

## Як показувати Артура

- **Лише анфас або згори.** Ми дивимося на нього, а він — на нас.
- **Маленький, і видно його тіло**, а не лише голову.
- **Ніколи не в профіль.** У профіль він не милий.
- **Не перемальовувати й не «стилізувати».** Беремо цей малюнок. Можна підтемнити або підсвітити, щоб він вписався в сцену, але форма й риси лишаються як є.
- **Не сплющувати й не розтягувати.** Лише пропорційне зменшення чи збільшення.

## Схованки

У кількох темах Артур ховається, по одному місцю на тему. Натиснеш — він іде, доки програму не перезапустять повністю. У Різдвяній темі він живе в кімнаті й нікуди не йде. Де саме схованки — лише в коді (`ui/Peek.kt` на телефоні, `Controls/PeekingArthur.cs` на ПК). У списку змін і README про них не пишемо.

## Де він у коді

- Телефон: `android/app/src/main/res/drawable-nodpi/arthur.webp`, малюється в `ui/ChristmasScene.kt` (кліпає кожні ~5 секунд).
- ПК: `windows/MicBridge/Assets/arthur.png`, малюється в `Controls/ChristmasScene.cs`.
- Обидві копії трохи притемнені й мають теплий відсвіт з боку каміна. Оригінал — `arthur.png` у цій теці.

---

*Note for contributors and AI helpers (English):* Arthur is the MicBridge mascot, a small elephant drawn by GoosEK5.
Use this drawing as it is. Show him only from the front or from above, small, with his body visible, and never in profile.
Do not redraw or restyle him, and never squash or stretch him (scale both ways equally); light grading to fit a scene is fine. He also hides in a few themes (see the code); the changelog never mentions it.
