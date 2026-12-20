<?php
// Prints payment dates in a range as the server computes them.
// Usage: php dev/gen_occurrences.php <path to a Wallos checkout>
require rtrim($argv[1] ?? '../Wallos', '/') . '/includes/budget_period_calculations.php';

mt_srand(2);
$edges = ['2024-01-31', '2024-02-29', '2025-02-28', '2026-03-31', '2026-04-30', '2026-12-31', '2027-01-30'];
$date = fn() => mt_rand(0, 2) === 0 ? $GLOBALS['edges'][mt_rand(0, 6)]
    : date('Y-m-d', gmmktime(0, 0, 0, 1, 1, 2024) + mt_rand(0, 1400) * 86400);

for ($i = 0; $i < 1500; $i++) {
    $row = ['cycle' => mt_rand(1, 5), 'frequency' => mt_rand(1, 4), 'next_payment' => $date(),
        'auto_renew' => mt_rand(0, 4) === 0 ? 0 : 1,
        'anchor_date' => mt_rand(0, 1) ? '2020-01-' . sprintf('%02d', mt_rand(28, 31)) : ''];
    $from = (new DateTime($row['next_payment']))->modify(sprintf('%+d days', mt_rand(-420, 420)));
    $to = (clone $from)->modify('+' . mt_rand(0, 62) . ' days');
    $dates = array_map(fn($d) => $d->format('Y-m-d'), getSubscriptionOccurrencesInRange($row, $from, $to));

    echo implode("\t", [$row['cycle'], $row['frequency'], $row['next_payment'], $row['anchor_date'], $row['auto_renew'],
        $from->format('Y-m-d'), $to->format('Y-m-d'), implode(',', $dates)]), "\n";
}
