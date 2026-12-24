# Задание: графика для Android-приложения WAAAGH!

Ты рисуешь ассеты для приложения-будильника в стиле орков. К сообщению приложена картинка `waaagh_banner.png`: это эталон стиля. Все ассеты должны выглядеть так, будто их нарисовал тот же художник.

## Как работать

1. Делай **по одному ассету за раз**, в порядке списка. Каждый ассет — отдельное изображение, не коллаж.
2. После каждого назови имя файла и жди ответа «дальше» или правок.
3. Соблюдай общие правила ниже для каждой картинки.

## Куда сохранять (для Ильи)

Готовые картинки положить в папку, имена файлов — точно как в заголовках ассетов:

`source/ui/`

ChatGPT: под каждой картинкой напиши имя файла, под которым её сохранить.

## Общие правила

- **Style:** hand-painted grimdark ork scrap metal, chipped paint, rust, scratches, dents, rivets. Hard light from the top left. Same palette and brushwork as the attached image.
- **Original design:** no logos, no faction symbols, no copies of existing characters.
- **No text:** no letters, digits, signatures or watermarks. Приложение само выводит надписи.
- **View:** straight front view, no perspective, no tilt.
- **Background:** transparent PNG. Если прозрачность недоступна — чистый чёрный `#000000`, без градиента, свечения и тени на фоне.
- **Framing:** объект целиком в кадре, не обрезан, с небольшим отступом от краёв.

## Ассеты

### 1. `plate_card.png` — 1536×1024
Подложка карточки, поверх неё будет текст.

> A wide rusty dark iron plate with jagged hand-cut edges and one rivet in each corner. The center is calm, dark and low-contrast so light text stays readable. All rivets, dents and heavy rust stay close to the corners. The middle of each edge is fairly even, so the plate can be stretched.

### 2. `button_red.png` — 1536×1024
Главная кнопка, поверх неё будет светлый текст.

> A wide horizontal metal button plate, proportions about 4:1, centered in the frame. Chipped red paint over dark iron, jagged edges, a small rivet near each corner. Calm, even center for text.

### 3. `button_green.png` — 1536×1024
Сделай **правкой ассета 2**, форма должна совпасть.

> The same button, identical shape, rivets and scratches. Only change the paint to chipped ork green.

### 4. `button_iron.png` — 1536×1024
Сделай **правкой ассета 2**, форма должна совпасть.

> The same button, identical shape, rivets and scratches. Remove the paint: bare dark iron with rust.

### 5. `ork_ring.png` — 1024×1024
Экран звонящего будильника.

> A furious green ork boss, head and shoulders, roaring at the viewer with huge tusks. He holds up a crude alarm clock with two bells, built from scrap metal. Loud, funny, full of energy. No blood or gore. No digits on the clock face, only simple marks and hands.

### 6. `ork_sleep.png` — 1024×1024
Экран режима сна.

> A fat green ork boss snoring, asleep on a pile of scrap metal. A tiny goblin stands beside him with a finger to its lips, asking for silence. Dim, calm night mood, funny.

### 7. `icons.png` — 1536×1024
Иконки вкладок, я разрежу их сам.

> Three separate icons in one horizontal row with wide empty gaps between them, equal size: (1) a crude alarm clock with two bells, (2) a crescent moon cut from scrap metal, (3) a wrench crossed with a gear. Bold simple silhouettes, readable at 24 pixels, very little small detail.

### 8. `switch.png` — 1536×1024
Детали переключателя, я разрежу их сам.

> Two separate objects side by side with a wide empty gap: (1) an empty horizontal metal slot for a toggle switch, proportions about 2:1, dark inside; (2) a big round domed bolt that would slide inside that slot, its diameter equal to the slot height.

## Проверка перед отправкой

- Нет букв, цифр и водяных знаков.
- Фон прозрачный или чисто чёрный.
- Центр карточки и кнопок спокойный, текст на нём будет читаться.
- Кнопки 2, 3 и 4 одинаковы по форме и положению в кадре.
