#!/usr/bin/env python3
"""Writes a demo JSON backup (format v2) for screenshots: `python3 tools/demo_backup.py out.json [YYYY-MM-DD]`.

Debug builds load it with:
  adb push out.json /data/local/tmp/demo.json
  adb shell run-as app.receiptai cp /data/local/tmp/demo.json files/demo.json
  adb shell am broadcast -n app.receiptai/.debug.DemoSeedReceiver
"""
import datetime as dt
import json
import random
import sys
import zoneinfo

random.seed(7)
TZ = zoneinfo.ZoneInfo("Asia/Almaty")
today = dt.date.fromisoformat(sys.argv[2]) if len(sys.argv) > 2 else dt.date.today()


def ms(day: dt.date, hour=12, minute=0):
    return int(dt.datetime(day.year, day.month, day.day, hour, minute, tzinfo=TZ).timestamp() * 1000)


def argb(hex_rgb: str) -> int:
    v = 0xFF000000 | int(hex_rgb, 16)
    return v - (1 << 32)  # signed Int as Android stores it


cats = [
    ("Продукты", "2E7D32", 180_000), ("Кафе и рестораны", "EF6C00", 60_000),
    ("Авто", "1565C0", 35_000), ("Дом и быт", "6D4C41", 0),
    ("Здоровье и аптека", "C62828", 25_000), ("Развлечения", "8E24AA", 30_000),
    ("Одежда и обувь", "AD1457", 0), ("Связь и интернет", "00838F", 8_000), ("Подписки", "5E35B1", 10_000), ("Такси", "F9A825", 20_000), ("Коммунальные платежи", "455A64", 30_000),
    ("Электроника", "37474F", 0),
]
categories = [dict(id=i + 1, name=n, color=argb(c), limitCents=l * 100, auto=False) for i, (n, c, l) in enumerate(cats)]
cid = {c["name"]: c["id"] for c in categories}

accounts = [
    dict(id=1, name="Общий счёт", type="cash", bank="", cardLast4="", currency="KZT", initialCents=145_000_00, color=argb("5E7D6B"), isDefault=True, archived=False),
    dict(id=2, name="Kaspi Gold", type="card", bank="Kaspi", cardLast4="4417", currency="KZT", initialCents=210_000_00, color=argb("E53935"), isDefault=False, archived=False),
    dict(id=3, name="Halyk", type="card", bank="Halyk", cardLast4="8023", currency="KZT", initialCents=95_000_00, color=argb("2E7D32"), isDefault=False, archived=False),
    dict(id=4, name="Депозит", type="deposit", bank="Kaspi", cardLast4="", currency="KZT", initialCents=600_000_00, color=argb("F9A825"), isDefault=False, archived=False),
]

# merchant, category, [(item, min, max)], weight, account
shops = [
    ("Magnum", "Продукты", [("Молоко 3,2%", 590, 690), ("Хлеб Бородинский", 320, 420), ("Курица филе", 2400, 3200), ("Яблоки", 900, 1400), ("Сыр Российский", 2100, 2900), ("Гречка", 650, 900)], 9, 2),
    ("Small", "Продукты", [("Вода 1,5 л", 250, 330), ("Йогурт", 380, 520), ("Бананы", 700, 1100)], 6, 1),
    ("Arbuz.kz", "Продукты", [("Овощи набор", 3500, 5200), ("Рыба сёмга", 6900, 8900), ("Кофе в зёрнах", 5400, 6900)], 2, 2),
    ("Coffee Boom", "Кафе и рестораны", [("Капучино", 1500, 1900), ("Круассан", 1100, 1400)], 6, 2),
    ("Del Papa", "Кафе и рестораны", [("Паста карбонара", 4200, 4900), ("Лимонад", 1600, 1900)], 2, 3),
    ("Yandex Go", "Такси", [("Поездка", 900, 2600)], 7, 2),
    ("Helios АЗС", "Авто", [("АИ-95", 9000, 15000)], 2, 3),
    ("Europharma", "Здоровье и аптека", [("Витамин D3", 3900, 4600), ("Нурофен", 1800, 2300)], 2, 1),
    ("Kinopark", "Развлечения", [("Билет", 2800, 3500), ("Попкорн", 1900, 2400)], 2, 2),
    ("Steam", "Подписки", [("Игра", 4500, 9900)], 1, 2),
    ("LC Waikiki", "Одежда и обувь", [("Худи", 9900, 14900), ("Носки 3 пары", 1990, 2490)], 1, 3),
    ("Технодом", "Электроника", [("Наушники TWS", 24900, 34900)], 1, 2),
]

receipts, items, incomes = [], [], []
start = (today.replace(day=1) - dt.timedelta(days=1)).replace(day=1)  # first day of the previous month
rid = iid = 0
day = start
while day <= today:
    for _ in range(random.choice([1, 2, 2, 3])):
        shop = random.choices(shops, weights=[s[3] for s in shops])[0]
        merchant, cat, pool, _, acc = shop
        rid += 1
        chosen = random.sample(pool, k=random.randint(1, min(3, len(pool))))
        total = 0
        for name, lo, hi in chosen:
            iid += 1
            qty = 1.0
            s = random.randint(lo, hi) * 100
            total += s
            items.append(dict(id=iid, receiptId=rid, name=name, qty=qty, sumCents=s, categoryId=cid[cat]))
        receipts.append(dict(id=rid, merchant=merchant, dateMillis=ms(day, random.randint(9, 21), random.randint(0, 59)),
                             totalCents=total, currency="KZT", source=random.choice(["camera", "camera", "gallery", "share", "manual"]),
                             rawText="", fileUri=None, fingerprint=f"demo-{rid}", accountId=acc))
    day += dt.timedelta(days=1)

# One big purchase last month, so the month-over-month delta has something to show.
rid += 1; iid += 1
receipts.append(dict(id=rid, merchant="Технодом", dateMillis=ms(start.replace(day=12), 18), totalCents=89_990_00, currency="KZT",
                     source="camera", rawText="", fileUri=None, fingerprint=f"demo-{rid}", accountId=2))
items.append(dict(id=iid, receiptId=rid, name="Робот-пылесос", qty=1.0, sumCents=89_990_00, categoryId=cid["Электроника"]))

# Monthly fixed costs as plain receipts.
for month_start in (start, today.replace(day=1)):
    for merchant, cat, name, amount, d, acc in [
        ("Арендодатель", "Дом и быт", "Аренда квартиры", 180_000, 1, 2),
        ("Астана ЕРЦ", "Коммунальные платежи", "Коммунальные услуги", 23_400, 3, 3),
        ("Beeline", "Связь и интернет", "Тариф Beeline", 4_990, 2, 2),
        ("Яндекс Плюс", "Подписки", "Подписка", 2_990, 2, 2),
    ]:
        dd = month_start.replace(day=d)
        if dd > today:
            continue
        rid += 1
        iid += 1
        receipts.append(dict(id=rid, merchant=merchant, dateMillis=ms(dd, 10), totalCents=amount * 100, currency="KZT",
                             source="manual", rawText="", fileUri=None, fingerprint=f"demo-{rid}", accountId=acc))
        items.append(dict(id=iid, receiptId=rid, name=name, qty=1.0, sumCents=amount * 100, categoryId=cid[cat]))

n = 0
for month_start in (start, today.replace(day=1)):
    for note, cat, amount, d, acc in [("Зарплата", "Зарплата", 650_000, 5, 2), ("Фриланс: лендинг", "Подработка", 120_000, 18, 3), ("Кэшбэк Kaspi", "Кэшбэк и бонусы", 7_340, 25, 2)]:
        dd = month_start.replace(day=d)
        if dd > today:
            continue
        n += 1
        incomes.append(dict(id=n, dateMillis=ms(dd, 11), amountCents=amount * 100, note=note, category=cat, accountId=acc))

later = today + dt.timedelta(days=30)
recurring = [
    dict(id=1, name="Аренда квартиры", amountCents=180_000_00, currency="KZT", isIncome=False, category="Дом и быт", period="month", nextDateMillis=ms(later.replace(day=1)), autoBook=True, remind=True, active=True, anchorDay=1, accountId=2),
    dict(id=2, name="Beeline", amountCents=4_990_00, currency="KZT", isIncome=False, category="Связь и интернет", period="month", nextDateMillis=ms(later.replace(day=2)), autoBook=True, remind=False, active=True, anchorDay=2, accountId=2),
    dict(id=3, name="Яндекс Плюс", amountCents=2_990_00, currency="KZT", isIncome=False, category="Подписки", period="month", nextDateMillis=ms(later.replace(day=2)), autoBook=False, remind=True, active=True, anchorDay=2, accountId=2),
    dict(id=4, name="Зарплата", amountCents=650_000_00, currency="KZT", isIncome=True, category="Зарплата", period="month", nextDateMillis=ms(later.replace(day=5)), autoBook=False, remind=True, active=True, anchorDay=5, accountId=2),
]
goals = [
    dict(id=1, name="Отпуск в Турции", targetCents=800_000_00, savedCents=312_000_00, deadlineMillis=ms(dt.date(today.year + 1, 6, 1)), color=argb("00897B")),
    dict(id=2, name="MacBook Air", targetCents=900_000_00, savedCents=540_000_00, deadlineMillis=ms(dt.date(today.year + 1, 3, 1)), color=argb("5C6BC0")),
    dict(id=3, name="Подушка безопасности", targetCents=1_500_000_00, savedCents=1_120_000_00, deadlineMillis=0, color=argb("F4511E")),
]
transfers = [dict(id=1, fromAccountId=2, toAccountId=4, amountCents=100_000_00, dateMillis=ms(start.replace(day=6)), note="В копилку")]
chat = [
    dict(id=1, fromUser=True, text="Где я больше всего трачу в этом месяце?", timeMillis=ms(today, 9)),
    dict(id=2, fromUser=False, text="Больше всего уходит на «Дом и быт» (аренда) и «Продукты». Кафе выросли на 18% к прошлому месяцу — в основном Coffee Boom по будням.", timeMillis=ms(today, 9, 1)),
]

data = dict(version=2, categories=categories, receipts=receipts, items=items, incomes=incomes, learnedTokens=[], chat=chat,
            recurring=recurring, goals=goals, accounts=accounts, transfers=transfers)
with open(sys.argv[1], "w", encoding="utf-8") as f:
    json.dump(data, f, ensure_ascii=False)
print(f"{len(receipts)} receipts, {len(items)} items, {len(incomes)} incomes -> {sys.argv[1]}")
