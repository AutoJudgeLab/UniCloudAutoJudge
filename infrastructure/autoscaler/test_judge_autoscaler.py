import io
import unittest

import judge_autoscaler as a


class FakeRedis:
    def __init__(self, groups, xlen=0, missing=False):
        self.groups, self.xlen, self.missing = groups, xlen, missing

    def call(self, *args):
        if args[0] == "XINFO":
            if self.missing:
                raise a.RedisError("ERR no such key")
            return self.groups
        if args[0] == "XLEN":
            return self.xlen
        raise AssertionError(args)


class AutoscalerTest(unittest.TestCase):
    def test_resp_parser(self):
        raw = b"*2\r\n*4\r\n$4\r\nname\r\n$13\r\njudge-workers\r\n$7\r\npending\r\n:3\r\n$-1\r\n"
        self.assertEqual(a.read_reply(io.BytesIO(raw)), [["name", "judge-workers", "pending", 3], None])
        with self.assertRaises(a.RedisError):
            a.read_reply(io.BytesIO(b"-WRONGPASS invalid\r\n"))

    def test_backlog_is_lag_plus_pending(self):
        groups = [["name", "other", "pending", 9, "lag", 9], ["name", "judge-workers", "pending", 2, "lag", 5]]
        self.assertEqual(a.group_backlog(FakeRedis(groups), "s", "judge-workers"), 7)

    def test_unknown_lag_falls_back_to_stream_length(self):
        groups = [["name", "judge-workers", "pending", 1, "lag", None]]
        self.assertEqual(a.group_backlog(FakeRedis(groups, xlen=10), "s", "judge-workers"), 11)

    def test_missing_stream_or_group(self):
        self.assertEqual(a.group_backlog(FakeRedis([], missing=True), "s", "g"), 0)
        self.assertEqual(a.group_backlog(FakeRedis([], xlen=4), "s", "g"), 4)

    def test_desired_workers(self):
        self.assertEqual(a.desired_workers(0, 4, 0, 2), 0)
        self.assertEqual(a.desired_workers(1, 4, 0, 2), 1)
        self.assertEqual(a.desired_workers(5, 4, 0, 2), 2)
        self.assertEqual(a.desired_workers(800, 4, 0, 2), 2)
        self.assertEqual(a.desired_workers(0, 4, 1, 2), 1)


if __name__ == "__main__":
    unittest.main()
