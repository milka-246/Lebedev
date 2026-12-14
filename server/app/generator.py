"""Генератор системных комплексов: простой алгоритм по сложности и длительности, без ML."""

import random

from .models import Difficulty, Exercise

_ORDER = [Difficulty.easy, Difficulty.medium, Difficulty.hard]


def generate_workout(
    exercises: list[Exercise], difficulty: Difficulty, target_duration_sec: int, seed: int | None = None
) -> list[Exercise]:
    """Набирает упражнения не сложнее заданного уровня, пока не наберётся целевая длительность.

    Сначала берутся упражнения ровно заданной сложности, затем более лёгкие.
    Упражнения не повторяются; итог не превышает цель больше чем на одно упражнение.
    """
    allowed = _ORDER[: _ORDER.index(difficulty) + 1]
    pool = [e for e in exercises if e.difficulty_level in allowed]
    if not pool:
        return []
    rnd = random.Random(seed)
    rnd.shuffle(pool)
    pool.sort(key=lambda e: e.difficulty_level != difficulty)  # стабильная сортировка: нужная сложность вперёд

    picked: list[Exercise] = []
    total = 0
    for ex in pool:
        if total >= target_duration_sec:
            break
        picked.append(ex)
        total += ex.duration_sec
    return picked
