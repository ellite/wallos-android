<?php
// Prints budget periods as the server computes them.
// Usage: php dev/gen_periods.php <path to a Wallos checkout>
require rtrim($argv[1] ?? '../Wallos', '/') . '/includes/budget_period_calculations.php';

mt_srand(3);
$types = ['weekly', 'fortnightly', 'semimonthly', 'monthly'];
$edges = ['2024-01-31', '2024-02-29', '2025-02-28', '2026-03-31', '2026-04-30', '2026-12-31', '2027-01-01', '2027-01-30'];
$date = fn() => mt_rand(0, 2) === 0 ? $GLOBALS['edges'][mt_rand(0, 7)]
    : date('Y-m-d', gmmktime(0, 0, 0, 1, 1, 2024) + mt_rand(0, 1400) * 86400);

for ($i = 0; $i < 1500; $i++) {
    [$type, $anchor, $second, $today] = [$types[mt_rand(0, 3)], $date(), mt_rand(1, 31), $date()];
    $period = getActiveBudgetPeriod(new DateTime($today), $type, $anchor, $second);
    echo implode("\t", [$type, $anchor, $second, $today, $period['start']->format('Y-m-d'), $period['end']->format('Y-m-d')]), "\n";
}
