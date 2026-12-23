"""The course books: sources in tools/<name>/src/, output in app/src/main/assets/scores/<name>/."""

BOOKS = {
    "beyer": {
        "short": "拜厄",
        "composer": "Ferdinand Beyer (Op. 101)",
        "source": "https://imslp.org/wiki/Special:ReverseLookup/81208",
        "edition": "Edition Peters No. 2721 (rev. A. Ruthardt, 1895)",
        "license": "Public Domain",
        "common_time": True,
    },
    "thompson1": {
        "short": "小汤1",
        "composer": "John Thompson",
        "source": "John Thompson's Easiest Piano Course, Part One",
        "edition": "The Willis Music Co., W.M.Co. 7259 (1955), owner's copy",
        "license": "© 1955 The Willis Music Co. (private use)",
        "common_time": False,
    },
    "thompson2": {
        "short": "小汤2",
        "composer": "John Thompson",
        "source": "John Thompson's Easiest Piano Course, Part Two（中文版）",
        "edition": "The Willis Music Co. (1955); Chinese edition 上海音乐出版社, owner's copy",
        "license": "© 1955 The Willis Music Co.；中文版 上海音乐出版社 (private use)",
        "common_time": False,
    },
}
