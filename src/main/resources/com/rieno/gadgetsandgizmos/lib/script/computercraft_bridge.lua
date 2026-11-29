local bridge = __gng_addon
__gng_addon = nil
local functions, refs, nextRef = {}, setmetatable({}, {__mode = 'k'}), 0
local function encode(value, depth, active, budget)
    if depth > 16 or budget[1] > 4096 then error('Addon value exceeds the table limit', 0) end
    budget[1] = budget[1] + 1
    local kind = type(value)
    if kind == 'function' then
        local ref = refs[value]
        if not ref then
            if nextRef >= 4096 then error('Too many addon function handles', 0) end
            nextRef = nextRef + 1 ref = nextRef refs[value], functions[ref] = ref, value
        end
        return {kind = 'function', ref = ref}
    elseif kind == 'table' then
        if active[value] then error('Recursive addon result', 0) end
        active[value] = true
        local entries = {}
        for key, val in pairs(value) do
            if type(key) == 'string' or type(key) == 'number' then entries[#entries + 1] = {key, encode(val, depth + 1, active, budget)} end
        end
        active[value] = nil
        return {kind = 'table', entries = entries}
    elseif kind == 'string' then
        if #value > 32768 then error('Addon text exceeds its limit', 0) end
        return value
    elseif kind == 'number' or kind == 'boolean' or kind == 'nil' then return value
    else error('Unsupported addon result: ' .. kind, 0) end
end
local function packed(...)
    local result = table.pack(...)
    for idx = 1, result.n do result[idx] = encode(result[idx], 0, {}, {0}) end
    return result
end
local apis, modules = {}, {}
local builtins = {colors=true, colours=true, disk=true, gps=true, help=true, io=true, keys=true, paintutils=true,
    parallel=true, peripheral=true, rednet=true, redstone=true, rs=true, settings=true, term=true, textutils=true,
    vector=true, window=true, command=true, commands=true, turtle=true, pocket=true, http=true}
for _, name in ipairs(bridge.apis()) do if not builtins[name] then apis[name] = encode(_G[name], 0, {}, {0}) end end
for _, file in ipairs(fs.list('/rom/apis')) do
    local name = file:gsub('%.lua$', '')
    if not builtins[name] and type(_G[name]) == 'table' then apis[name] = encode(_G[name], 0, {}, {0}) end
end
for _, name in ipairs(bridge.modules()) do modules[name] = encode(require(name), 0, {}, {0}) end
apis.fs = encode(fs, 0, {}, {0})
bridge.ready(apis, modules)
local hub = peripheral.wrap('back')
local tasks = {}
local function resume(task, event)
    if task.filter and task.filter ~= event[1] and event[1] ~= 'terminate' then return end
    local ok, filter = coroutine.resume(task.thread, table.unpack(event, 1, event.n or #event))
    if not ok then bridge.complete(task.id, false, packed(tostring(filter))) task.dead = true
    elseif coroutine.status(task.thread) == 'dead' then task.dead = true
    else task.filter = filter end
end
while true do
    local command = bridge.next()
    while command do
        local req = command
        local task = {id = req.id, thread = coroutine.create(function()
            local values
            if req.kind == 'function' then
                local fn = assert(functions[req.ref], 'Addon function is no longer available')
                values = packed(fn(table.unpack(req.args, 1, req.args.n or #req.args)))
            elseif req.name == 'back' then values = packed(peripheral.call('back', req.method, table.unpack(req.args, 1, req.args.n or #req.args)))
            else values = packed(hub.callRemote(req.name, req.method, table.unpack(req.args, 1, req.args.n or #req.args))) end
            bridge.complete(req.id, true, values)
        end)}
        tasks[#tasks + 1] = task resume(task, {})
        command = bridge.next()
    end
    for idx = #tasks, 1, -1 do if tasks[idx].dead then table.remove(tasks, idx) end end
    local event = table.pack(os.pullEventRaw())
    bridge.event(table.unpack(event, 1, event.n))
    for _, task in ipairs(tasks) do if not task.dead then resume(task, event) end end
end
