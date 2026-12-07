"""The few statistics the analysis needs, with the standard library only."""

import math

Z95 = 1.959963984540054


def wilson(successes, total, z=Z95):
    """Wilson score interval for a proportion; stays inside [0, 1] and is not empty at 0 or 100%."""
    if total <= 0:
        return None
    p = successes / total
    denominator = 1 + z * z / total
    centre = (p + z * z / (2 * total)) / denominator
    half = z * math.sqrt(p * (1 - p) / total + z * z / (4 * total * total)) / denominator
    low = 0.0 if successes == 0 else max(0.0, centre - half)
    high = 1.0 if successes == total else min(1.0, centre + half)
    return low, high


def percentile(values, fraction):
    """Linear interpolation between the closest ranks."""
    if not values:
        return None
    ordered = sorted(values)
    position = (len(ordered) - 1) * fraction
    lower = math.floor(position)
    upper = math.ceil(position)
    return ordered[lower] + (ordered[upper] - ordered[lower]) * (position - lower)


def proportion(successes, total):
    interval = wilson(successes, total)
    return {
        "count": successes,
        "total": total,
        "share": successes / total if total else None,
        "ci95": [round(bound, 4) for bound in interval] if interval else None,
    }


def distribution(values):
    return {
        "n": len(values),
        "p50": percentile(values, 0.5),
        "p95": percentile(values, 0.95),
        "p99": percentile(values, 0.99),
        "max": max(values) if values else None,
    }
