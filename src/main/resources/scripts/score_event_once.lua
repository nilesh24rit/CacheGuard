-- Atomically award one event's points and move the per-user cursor.
-- KEYS[1] = risk hotlist sorted set, KEYS[2] = worker cursor key
-- ARGV[1] = username, ARGV[2] = Redis Stream ID, ARGV[3] = points
local candidate_ms, candidate_seq = string.match(ARGV[2], '^(%d+)%-(%d+)$')
if not candidate_ms then
    return redis.error_reply('invalid stream id')
end

local previous = redis.call('GET', KEYS[2])
if previous then
    local previous_ms, previous_seq = string.match(previous, '^(%d+)%-(%d+)$')
    if not previous_ms then
        return redis.error_reply('invalid worker cursor')
    end
    local is_older = tonumber(candidate_ms) < tonumber(previous_ms)
        or (tonumber(candidate_ms) == tonumber(previous_ms)
            and tonumber(candidate_seq) <= tonumber(previous_seq))
    if is_older then
        return tostring(redis.call('ZSCORE', KEYS[1], ARGV[1]) or '0')
    end
end

local points = tonumber(ARGV[3])
if not points or points < 0 then
    return redis.error_reply('invalid risk points')
end
local score = redis.call('ZSCORE', KEYS[1], ARGV[1]) or '0'
if points > 0 then
    score = redis.call('ZINCRBY', KEYS[1], points, ARGV[1])
end
redis.call('SET', KEYS[2], ARGV[2])
return tostring(score)
