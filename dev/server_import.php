<?php
// Checks that the server accepts an export written by the app, into a new account.
// Usage: php dev/server_import.php <path to a Wallos checkout> <export.json>
$root = rtrim($argv[1], '/');
require $root . '/tests/bootstrap.php';
require $root . '/includes/user_data_transfer.php';

$db = wallos_test_open_database();
wallos_test_create_user($db, 1, 'alice');
$logos = sys_get_temp_dir() . '/wallos-import-' . uniqid();
mkdir($logos);

print_r(wallos_import_user_data($db, 1, file_get_contents($argv[2]), $logos));
$result = $db->query('SELECT s.name, s.price, c.code, s.next_payment, s.cycle, s.logo <> \'\' AS has_logo FROM subscriptions s
    JOIN currencies c ON c.id = s.currency_id WHERE s.user_id = 1');
while ($row = $result->fetchArray(SQLITE3_ASSOC)) {
    echo implode(' | ', $row), "\n";
}
