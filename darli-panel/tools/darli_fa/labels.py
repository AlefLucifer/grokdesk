"""Persian names for the data-plane labels that reach the panel at runtime.

The kernel builds node and pool names in Chinese (`coloLabel()` returns
``"香港 HKG"``, the scanner writes remarks like ``IPv4_SJC圣何塞_491_6.12``), and those
strings arrive over the API *after* the page was translated, so the markup translator
cannot reach them. ``faLabel()`` — generated into the same block as ``faMsg()`` — replaces
them at the two places the panel renders them.

Keyed by ISO / IATA code instead of by the Chinese word: `tools/darli-fa-messages.py`
reads the Chinese forms out of ``packages/worker-core/src/data/pools.ts`` at generation
time, so adding a colo upstream shows up here as a missing-code error rather than as a
silently Chinese label.
"""

# IATA colo → Persian city name (mirrors COLO_CITY_RAW in data/pools.ts)
COLO_FA = {
    "HKG": "هنگ‌کنگ", "MFM": "ماکائو", "TPE": "تایپه", "KHH": "گائوسینگ",
    "NRT": "توکیو", "KIX": "اوساکا", "CTS": "ساپورو", "FUK": "فوکوئوکا",
    "OKA": "اکیناوا", "ICN": "سئول", "PUS": "بوسان", "SIN": "سنگاپور",
    "KUL": "کوالالامپور", "JHB": "جوهور بارو", "KCH": "کوچینگ", "BKK": "بانکوک",
    "CNX": "چیانگ‌مای", "URT": "سورات‌تانی", "SGN": "هو‌شی‌مین", "HAN": "هانوئی",
    "DAD": "دانانگ", "MNL": "مانیل", "CEB": "سبو", "CRK": "کلارک",
    "CGK": "جاکارتا", "DPS": "بالی", "JOG": "جوگیاکارتا", "MLG": "مالانگ",
    "BOM": "بمبئی", "MAA": "چنای", "DEL": "دهلی", "BLR": "بنگلور",
    "HYD": "حیدرآباد", "CCU": "کلکته", "AMD": "احمدآباد", "COK": "کوچین",
    "PNQ": "پونا", "DAC": "داکا", "CMB": "کولومبو", "KTM": "کاتماندو",
    "ISB": "اسلام‌آباد", "KHI": "کراچی", "LHE": "لاهور", "PNH": "پنوم‌پن",
    "VTE": "وینتیان", "BWN": "سری‌بگاوان", "ULN": "اولان‌باتور", "ACX": "شینگ‌ئی",
    "AVA": "آن‌سون", "CAN": "گوانگژو", "CGD": "چانگده", "CGO": "ژنگژو",
    "CKG": "چونگ‌کینگ", "CSX": "چانگشا", "CTU": "چنگدو", "CZX": "چانگژو",
    "DLC": "دالیان", "FOC": "فوجو", "FUO": "فوشان", "HAK": "چنگ‌مای",
    "HGH": "شائوکسینگ", "HYN": "تایژو", "JXG": "جیاکسینگ", "KHN": "نانتشانگ",
    "KMG": "کون‌مینگ", "KWE": "گوئی‌یانگ", "LHW": "لانژو", "LYA": "لوئیانگ",
    "PKX": "پکن", "SHA": "شانگهای", "SJW": "هنگ‌شوئی", "SZX": "شنژن",
    "TAO": "کینگ‌دائو", "TEN": "تونگ‌رن", "TNA": "ژی‌نان", "TYN": "یانگ‌کوان",
    "WUH": "ووهان", "XFN": "شیانگ‌یانگ", "XIY": "بائوجی", "DXB": "دبی",
    "DOH": "دوحه", "RUH": "ریاض", "JED": "جده", "DMM": "دمام",
    "KWI": "شهر کویت", "BAH": "ماناما", "MCT": "مسقط", "AMM": "عمّان",
    "BEY": "بیروت", "BGW": "بغداد", "TLV": "تل‌آویو", "HFA": "حیفا",
    "TBS": "تفلیس", "EVN": "ایروان", "GYD": "باکو", "ALA": "آلماتی",
    "NQZ": "آستانه", "FRU": "بیشکک", "DYU": "دوشنبه", "SYD": "سیدنی",
    "MEL": "ملبورن", "LAX": "لس‌آنجلس", "SJC": "سن‌خوزه", "SEA": "سیاتل",
    "ORD": "شیکاگو", "IAD": "واشینگتن", "EWR": "نیوارک", "YYZ": "تورنتو",
    "YVR": "ونکوور", "LHR": "لندن", "FRA": "فرانکفورت", "CDG": "پاریس",
    "AMS": "آمستردام", "MAD": "مادرید", "ARN": "استکهلم", "IST": "استانبول",
}

# ISO country code → Persian country name (mirrors COUNTRY_NAMES in data/pools.ts)
COUNTRY_FA = {
    "CN": "چین", "HK": "هنگ‌کنگ", "MO": "ماکائو", "TW": "تایوان",
    "JP": "ژاپن", "KR": "کرهٔ جنوبی", "SG": "سنگاپور", "MY": "مالزی",
    "TH": "تایلند", "VN": "ویتنام", "ID": "اندونزی", "PH": "فیلیپین",
    "IN": "هند", "BD": "بنگلادش", "LK": "سری‌لانکا", "NP": "نپال",
    "PK": "پاکستان", "BT": "بوتان", "MV": "مالدیو", "KH": "کامبوج",
    "LA": "لائوس", "BN": "برونئی", "MN": "مغولستان", "KZ": "قزاقستان",
    "KG": "قرقیزستان", "TJ": "تاجیکستان", "AZ": "آذربایجان", "GE": "گرجستان",
    "AM": "ارمنستان", "QA": "قطر", "SA": "عربستان سعودی", "KW": "کویت",
    "BH": "بحرین", "OM": "عمان", "JO": "اردن", "LB": "لبنان",
    "IQ": "عراق", "IL": "اسرائیل", "AE": "امارات", "AU": "استرالیا",
    "NZ": "نیوزیلند", "US": "آمریکا", "CA": "کانادا", "GB": "بریتانیا",
    "DE": "آلمان", "FR": "فرانسه", "NL": "هلند", "IT": "ایتالیا",
    "ES": "اسپانیا", "SE": "سوئد", "CH": "سوئیس", "AT": "اتریش",
    "PL": "لهستان", "RU": "روسیه", "TR": "ترکیه", "ZA": "آفریقای جنوبی",
    "BR": "برزیل", "AR": "آرژانتین", "CL": "شیلی", "MX": "مکزیک",
}

# Pool / Clash group names built by the kernel (sub-engine.ts POOL_LABELS, group lines)
POOL_FA = {
    "官方优选IP": "IPهای رسمی منتخب",
    "优选域名": "دامنه‌های منتخب",
    "远程API": "APIٔ راه دور",
    "测速CSV": "CSVٔ سرعت‌سنجی",
    "自动选择": "انتخاب خودکار",
    "故障转移": "جابه‌جایی خطا",
}
