-- Ifboard:
-- 1) 英文模式下直接打出的词也学进 ifb_learn（Windows 用；安卓英文键盘由 App 自己学）
--    放在 ascii_composer 之前，英文模式下只看按键、从不拦截（返回 kNoop）。
--    英文模式下按键不经过 Rime 组字，只能按「连续字母 + 空格 / 标点 / 回车」拼出一个词；
--    中途出现数字、方向键、Ctrl/Alt 组合等就作废这个词。词要打过两次才会拿来补全，偶尔拼错的不会冒出来。
-- 2) 组字中按数字键时，若「当前组字串 + 该数字」仍是某个个人补全词条或已学词的前缀，
--    则 push_input 这个数字并返回 kAccepted (1)，避免数字被 selector 当成选字导致候选消失；
--    否则返回 kNoop (2)，正常数字选字完全不受影响。
-- 3) 候选栏的方向键：方案配置里 ifboard/linear_arrows 为 true 时（横排候选栏），← → 选上 / 下一个词、↑ ↓ 翻页；
--    停在第一个候选再按 ← 才移动光标。Rime 自己就支持，这里只是把 _linear 打开。
-- 4) 退格改选刚才确认的词时，高亮回到第一个候选；ifboard/keep_highlight_on_back 为 true 时停在原来那个词上。
-- 5) 忘记候选词（Ctrl+Delete）：见 ifb_learn.lua。

local core = require("ifb_learn")

local IDLE_RESET = 8  -- 秒：两次按键隔太久就当作换了地方打字
local MIN_LEARNED_SHOW = 2
local MIN_PREFIX = 3
local MIN_PREFIX_MANUAL = 4
local MAX_WORD = 32

local function reset(env)
  env.buf = ""
  env.bad = false
end

local function flush(env)
  if not env.bad and #env.buf >= 3 then
    local schema = env.engine.schema and env.engine.schema.schema_id or nil
    pcall(core.learn, env.buf, schema)
  end
  reset(env)
end

local function init(env)
  reset(env)
  env.last = 0
end

local function is_alpha(c)
  return (c >= 0x41 and c <= 0x5a) or (c >= 0x61 and c <= 0x7a)
end

local function parse_count(v)
  return tonumber(string.match(v or "", "c=(%-?%d+)")) or 0
end

-- 与 ifb_learn.lua 保持相同的触发阈值，确保接住数字后过滤器一定能给出候选
local function has_manual_prefix(prefix)
  local list = core.manual
  if not list then return false end
  for _, e in ipairs(list) do
    local t = e.trigger
    if t then
      if e.alias then
        if t == prefix or (#prefix >= MIN_PREFIX and string.sub(t, 1, #prefix) == prefix) then
          return true
        end
      else
        if #prefix >= MIN_PREFIX_MANUAL and #t > #prefix and string.sub(t, 1, #prefix) == prefix then
          return true
        end
      end
    end
  end
  return false
end

local function has_learned_prefix(prefix)
  if #prefix < MIN_PREFIX then return false end
  local db = core.db
  if not db or not db:loaded() then return false end
  local blocked = core.blocked or {}
  local totals = {}
  local found = false
  pcall(function()
    local acc = db:query(prefix)
    local n = 0
    for k, v in acc:iter() do
      n = n + 1
      if n > 400 then break end
      local code = string.match(k, "^(.-) \t.+$")
      if code and not blocked[code] then
        local c = parse_count(v)
        if c > 0 then
          local t = (totals[code] or 0) + c
          totals[code] = t
          if t >= MIN_LEARNED_SHOW and (#code > #prefix or code == prefix) then
            found = true
            break
          end
        end
      end
    end
  end)
  return found
end

local function has_completion_prefix(prefix)
  if not prefix or #prefix < 2 or #prefix > MAX_WORD then return false end
  if not string.match(prefix, "^[%a][%w%-_'@%.]*$") then return false end
  return has_manual_prefix(prefix) or has_learned_prefix(prefix)
end

-- 供 ifb_learn_segmentor 复用，保持分段判断与按键拦截一致
core.has_completion_prefix = has_completion_prefix

local function func(key, env)
  local ctx = env.engine.context
  if key:release() then return 2 end

  local code = key.keycode
  env.back = code == 0xff08 and not env.keep_highlight

  -- 组字中按数字键：若拼上数字后仍是个人词条或已学词前缀，则并入组字串而非选字
  if not ctx:get_option("ascii_mode") and ctx:is_composing() then
    reset(env)
    if not key:ctrl() and not key:alt() and not key:super() and not key:shift()
        and code >= 0x30 and code <= 0x39 then
      local cur = ctx.input or ""
      if #cur >= 1 and #cur < MAX_WORD and string.match(cur, "^[%a][%w%-_'@%.]*$") then
        local ch = string.char(code)
        local ok, hit = pcall(has_completion_prefix, string.lower(cur .. ch))
        if ok and hit then
          ctx:push_input(ch)
          return 1
        end
      end
    end
    return 2
  end

  if not ctx:get_option("ascii_mode") or ctx:is_composing() then
    reset(env)
    return 2
  end

  -- 单独按下的修饰键
  if (code >= 0xffe1 and code <= 0xffee) then return 2 end
  local now = os.time()
  if now - (env.last or 0) > IDLE_RESET then reset(env) end
  env.last = now
  if key:ctrl() or key:alt() or key:super() then
    reset(env)
    return 2
  end
  if is_alpha(code) or (code == 0x27 and #env.buf > 0) then
    env.buf = env.buf .. string.char(code)
    if #env.buf > MAX_WORD then env.bad = true end
  elseif code == 0xff08 then
    -- 退格：删掉最后一个字母；删光了就重新开始
    if #env.buf > 0 then env.buf = string.sub(env.buf, 1, -2) else reset(env) end
  elseif code == 0x20 or code == 0xff0d or code == 0xff8d or code == 0x2e or code == 0x2c
      or code == 0x21 or code == 0x3f or code == 0x3b or code == 0x3a or code == 0x29 or code == 0x22 then
    flush(env)
  elseif (code >= 0x30 and code <= 0x39) or code == 0x40 or code == 0x2d or code == 0x5f
      or code == 0x2f or code == 0x5c then
    -- 数字、@、-、_、/ 夹在中间：多半是密码、网址、文件名，这个词不学
    env.bad = true
  else
    -- 方向键、Tab、Esc 等：光标可能已经挪走了
    reset(env)
  end
  return 2
end

-- 英文模式自动空格吞掉的字母（句点 / 逗号后补空格时由它直接上屏），按新词的第一个字母补进来
function core.on_swallowed_letter(ch)
  -- 由 ifb_ascii_autospace 调用；没有处理器实例时忽略
  if core.ascii_env then
    reset(core.ascii_env)
    core.ascii_env.buf = ch
  end
end

local function init_wrap(env)
  init(env)
  core.ascii_env = env
  env.back = false
  local ctx = env.engine.context
  local config = env.engine.schema and env.engine.schema.config or nil
  local function flag(name)
    local ok, v = pcall(function() return config:get_bool("ifboard/" .. name) end)
    return ok and v == true
  end
  env.keep_highlight = flag("keep_highlight_on_back")
  -- 下划线开头的是临时选项，换方案时会被清掉，所以每次都要设
  ctx:set_option("_linear", flag("linear_arrows"))
  -- 引擎先重新出候选，再轮到这里
  env.update_conn = ctx.update_notifier:connect(function(c)
    if not env.back then return end
    env.back = false
    if not c:has_menu() then return end
    local seg = c.composition:back()
    if seg and seg.selected_index > 0 then seg.selected_index = 0 end
  end)
  env.delete_conn = ctx.delete_notifier:connect(function(c) core.on_delete_first(c) end)
end

local function fini(env)
  if env.update_conn then env.update_conn:disconnect() end
  if env.delete_conn then env.delete_conn:disconnect() end
  env.update_conn, env.delete_conn = nil, nil
  if core.ascii_env == env then core.ascii_env = nil end
end

return { init = init_wrap, func = func, fini = fini }
