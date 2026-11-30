# Как проверяется Polylingy

Стандартный порядок проверки любой фичи или исправления. Большую часть делает `./gradlew check`; руками проверяется только то, что автоматизировать нельзя.

## Уровни тестов

| Уровень | Где | Что проверяет |
|---|---|---|
| Содержимое | `content/src/commonTest` | разметка, `validate()` каждого блока и типа упражнения, строгий разбор, туда-обратно |
| Правила | `core/src/commonTest` | файл курса (`CourseJson`), `CourseService`, `TextMatcher`, чекеры, каждая политика, сценарии `learning-model.md` (`ScenarioTest`), `StudyService` |
| Эталон SM-2 | `core/src/jvmTest/.../Sm2GoldenTest.kt` | 856 сдач из 0.1 через новый `replay()` |
| Схема формата | `content/src/jvmTest/.../SchemaTest.kt`, `core/src/jvmTest/.../CourseSchemaTest.kt` | образцы, курсы из `examples/` и всё, что пишет приложение, проходят `docs/course.schema.json`; сломанные — нет; поля схемы = поля классов, все типы на месте |
| Хранилище | `client/src/desktopTest` | SQLite, нечитаемые курсы, импорт/экспорт JSON и zip, картинки, пример курса и курсы из `examples/`, `checkCourse` (`CheckCourseTest`) |
| ViewModel | `app/src/desktopTest/.../courses` | логика списка курсов без UI |
| Витрина | `app/src/desktopTest/.../ui/ShowcaseUiTest.kt` | каждый тип упражнения и страница теории из примера курса: ввод, проверка, узкое окно; скриншоты `ex-*.png`, `theory*.png` |
| Подписи и звук | `app/src/desktopTest/.../ui/AnnotationsAudioUiTest.kt` | диалог с подписями и звуком, подписи выключены, китайский текст на узком окне, «послушай и выбери», плашки с подписями; скриншоты `theory-annotations*.png`, `theory-no-annotations.png`, `ex-listen*.png`, `ex-order-annotations.png` |
| Слои | `app/src/desktopTest/.../ui/LayersUiTest.kt` | рамки `email` и `article`, картинка сбоку и сверху (узкое окно), банк слов, выбор в тексте, `expand` с причиной ошибки, `fix` и пары; скриншоты `layers-*.png`, `ex-expand*.png`, `ex-fix*.png` |
| Выделение текста | `app/src/desktopTest/.../ui/TextSelectionUiTest.kt`; контраст — `PalettesTest` | страница теории и пример с вариантами выбора выделяются мышью и копируются (Ctrl+C) без подписей над словами и без вариантов; выделение рисуется во всех палитрах; скриншоты `selection-*.png` |
| **UI** | `app/src/desktopTest/.../ui/*UiTest.kt` | настоящие экраны: список курсов (`CourseListUiTest`, в том числе пометка «(from sources)» после версии у сборки из исходников; скриншот `course-list-from-sources.png`), путь от курса через теорию и упражнения до «на сегодня всё» и повторения на следующий день (`StudyUiTest`), добавление, правка и удаление юнитов и топиков с превью (`EditUiTest`), настройки курса — четыре вопроса, наборы, пересчёт прогресса, шаги лестницы чипами с датами, выбор последнего шага (до двух лет), «learned for good» / удвоение (`SettingsUiTest`, ряд шагов — `LadderStepsTest`; скриншоты `settings-ladder*.png`); страница «Admin» юнита и топика (`AdminTopicScrollEnterUiTest`: страница одного топика, страница в 1500 упражнений, до конца которой можно дойти, тонкий скроллбар, Enter проверяет и идёт дальше; скриншоты `admin-topic.png`, `admin-scrollbar.png`, `enter-checked.png`): вся теория и все упражнения на одной странице, проверка без записи в журнал, переключатель ответов (`AdminUiTest`; скриншоты `admin*.png`; та же страница настоящего юнита — `BuryatUnitShotsUiTest.adminPage`); для курсов «из фильма» и сравнения «до/после» — `FilmShotsUiTest` (запускается только с `FILM_SHOTS=<spec.json>`: страница Admin юнита с ответами, высота теории темы, нарезка по упражнениям; см. `.claude/skills/make-film-course`); на экране упражнений — пикеры «Конвейер» и «Чередование», прощённая и не прощённая опечатка (`StudyUiTest`) |
| Хранилище: копии, совместимость, объём | `client/src/desktopTest/.../DbBackupTest.kt`, `CompatibilityTest.kt`, `BigJournalTest.kt` | копия за день и перед миграцией, чистка, зеркало; база выпущенной схемы открывается текущим кодом (эталоны в `resources/compat/`, новый — `-Dpolylingy.makeBaseline=<имя>`); экран на журнале в 2000 ответов (по умолчанию) или 30 000 (`-Dpolylingy.perf=full`), время печатается строками `PERF` |
| Экстра-практика | `core/src/commonTest/.../study/PracticeTest.kt`, `app/src/desktopTest/.../ui/PracticeUiTest.kt` | практика не меняет прогресс, статусы и «что дальше» (прогресс по журналу с практикой и без неё одинаков); круги по упражнениям, области, фокус курса, выбор упражнения; статистика считает её активностью, но не прогрессом; экран с синей полосой, итог, «Practise more», кнопки на странице курса, юнита, топика; скриншоты `practice-*.png` |
| Статистика | `core/src/commonTest/.../study/StatisticsTest.kt`, `app/src/desktopTest/.../ui/StatisticsUiTest.kt` | числа из журнала: ответы по дням в поясе события, «верно» по `grading` курса, опечатки отдельно, серия, выучено сейчас и неделю назад (`replay` по журналу до даты), повторения вперёд по датам расписания, цель дня = лимит новых топиков, новые топики по дням; экран со вкладками и картой (наведение показывает день, страница не прыгает), без лимита и с пустым журналом; скриншоты `statistics*.png`, `stats-entrance-courses.png` |
| Ошибка в окне | `app/src/desktopTest/.../ui/ErrorUiTest.kt` | необработанная ошибка показывается диалогом, повторные считаются; скриншот `error-dialog.png` |
| **Скриншоты** | те же UI-тесты, вызов `screenshot("имя")` | PNG в `app/build/screenshots/` для просмотра глазами |

## UI-тесты

Покрытие строк для `content`, `core` и `client` проверяет Kover: меньше 90 % — `check` падает. Отчёт: `./gradlew koverHtmlReport`.

Запускают настоящий `App` без окна, в сцене размером с окно приложения (832×720), на базе в памяти и с часами, которые можно двигать. Файловые диалоги заменены заглушкой `FakeFiles`. Всё нужное — в `UiTestSupport.kt`:

```kotlin
@Test fun theNextDayTheCourseShowsWhatIsDue() = appTest(seed) {
    click("Grammar in Use")
    click("Present simple")
    click("Continue →")
    fill(1, "works")                   // ввод в пропуск 1
    click("Check")
    click("Next →")
    text("That’s all for today").assertIsDisplayed()

    clock.now = LocalDateTime(2026, 1, 16, 9, 0)
    click("Courses")
    text("to do today").assertIsDisplayed()
    screenshot("course-list-due")
}
```

- `appTest(seed = …) { … }` — запуск приложения с подготовленными данными (`seedSample()`, `seedCourse(json)`).
- `files.open("имя.json", json)` — что «выберет» пользователь в диалоге импорта; `files.saved` — что приложение сохранило.
- `click("текст")`, `menu("пункт")` (меню «⋯»), `fill(n, "текст")` (пропуск n), `text("текст")` — поиск и действия по видимому тексту.
- `appTest(storage = { … })` — своя база, например файл с нечитаемым курсом.
- `clock.now = …` — сдвинуть время, например, чтобы тема вернулась на повторение.
- Случайность зафиксирована (`Random(7)`), поэтому прогоны повторяемы.

## Скриншоты

`screenshot("имя")` сохраняет всю сцену вместе с открытыми диалогами и меню в `app/build/screenshots/имя.png`. Снимки не сравниваются с эталоном автоматически — их смотрят глазами (человек или Claude) после изменений вёрстки: обрезанный текст, наложения, цвета, отступы.

## Порядок работы над фичей

1. Правила и логика — тесты в `core`/`client`.
2. Экран — сценарий в `*UiTest.kt`, с `screenshot(…)` для новых или изменённых экранов.
3. `./gradlew check` — всё зелёное.
4. Просмотреть свежие скриншоты в `app/build/screenshots/`.
5. Руками — только то, что ниже.

## Что проверяется руками

- системные диалоги открытия и сохранения файла;
- настоящее окно: размер, минимальный размер, ресайз;
- отрисовка шрифтов Windows в реальном окне;
- импорт настоящих курсов из `examples/` через диалог.

Установщик: `./gradlew :app:releaseMsi`. Без установки в систему его можно проверить так: `msiexec /a <msi> /qn TARGETDIR=<пустая папка>` раскладывает программу, в `app/Polylingy.cfg` добавить строку `java-options=-Dpolylingy.dataDir=<временная папка>` и запустить `Polylingy.exe` — в журнале должно быть «Added the bundled course», при втором запуске в `backups/` появляется копия. Установку поверх старой версии и ярлык проверяет человек.

Разработка и релиз: `scripts/relaunch.ps1` (или `./gradlew :app:run`) работает с `<Documents>/polylingy`, установленное приложение — с `%LOCALAPPDATA%\Polylingy data`.
