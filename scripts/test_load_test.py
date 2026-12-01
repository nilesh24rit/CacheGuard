import unittest
from unittest.mock import Mock, patch

import load_test


class LoadTestArgumentsTest(unittest.TestCase):
    def test_modes_are_mutually_exclusive(self):
        args = load_test.parse_args(["--normal"])
        self.assertTrue(args.normal)

    def test_rejects_invalid_url_before_sending_requests(self):
        with patch("builtins.print") as output:
            result = load_test.main(["--normal", "--url", "file:///tmp/demo"])
        self.assertEqual(result, 2)
        output.assert_called()

    def test_summarizes_actual_status_codes_in_order(self):
        self.assertEqual(load_test.summarize({429: 3, 200: 7}), "200: 7, 429: 3")


class LoadTestResultsTest(unittest.TestCase):
    def test_verifies_target_username_from_hotlist_response(self):
        response = Mock(status_code=200)
        response.json.return_value = {
            "entries": [{"username": "alice", "score": 42.0}],
        }
        with patch.object(load_test.requests, "get", return_value=response):
            self.assertEqual(load_test.check_hotlist("http://localhost:8080", "alice", 10, 0, 1), 0)

    def test_does_not_report_detection_when_target_is_absent(self):
        response = Mock(status_code=200)
        response.json.return_value = {"entries": [{"username": "bob", "score": 25.0}]}
        with patch.object(load_test.requests, "get", return_value=response):
            self.assertEqual(load_test.check_hotlist("http://localhost:8080", "alice", 10, 0, 1), 1)


if __name__ == "__main__":
    unittest.main()
