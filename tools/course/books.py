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
        # Still under copyright in the US: keep the repo and builds private.
        "license": "© 1955 The Willis Music Co. (private use)",
        "common_time": False,
    },
}
