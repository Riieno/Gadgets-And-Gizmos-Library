-- Install an event-driven terminal shell inside each script's own Lua environment.
return function(env)
    local unpack = table.unpack or unpack
    local function compile(source, name, target)
        return env.load(source, name, 't', target or env)
    end
    local function download(value)
        if type(value) ~= 'string' then error('Expected a Pastebin ID or raw URL', 3) end
        local id = value:match('^([%w]+)$') or value:match('^https://pastebin%.com/raw/([%w]+)/?$')
        if not id then error('Expected a Pastebin ID or https://pastebin.com/raw/ID', 3) end
        local response, reason = env.http.get('https://pastebin.com/raw/' .. id)
        if not response then error(reason or 'Download failed', 3) end
        local ok, source = pcall(response.readAll)
        response.close()
        if not ok then error(source, 3) end
        return source, '@pastebin/' .. id
    end
    env.pastebin = {}
    env.pastebin.run = function(url, ...)
        local source, name = download(url)
        local fn, reason = compile(source, name)
        if not fn then error(reason, 2) end
        return fn(...)
    end
    env.pastebin.import = function(url)
        local source, name = download(url)
        local api = setmetatable({}, {__index = env})
        api._G = api
        local fn, reason = compile(source, name, api)
        if not fn then error(reason, 2) end
        local value = fn()
        if value ~= nil then return value end
        api._G = nil
        return api
    end

    local directory, searchPath, running, exiting = '', '.:/rom/programs:/rom/programs/http:/rom/programs/advanced', {}, false
    local aliases = {dir = 'ls', copy = 'cp', move = 'mv', delete = 'rm', rename = 'mv', cat = 'type', cls = 'clear'}
    local history, builtins = {}, {}
    local shell = {}
    local function words(line)
        local args, word, quote, started = {}, '', nil, false
        for i = 1, #line do
            local ch = line:sub(i, i)
            if quote then
                if ch == quote then quote = nil else word = word .. ch end
            elseif ch == '"' or ch == "'" then quote, started = ch, true
            elseif ch:match('%s') then
                if started then args[#args + 1], word, started = word, '', false end
            else word, started = word .. ch, true end
        end
        if quote then error('Unclosed quote', 2) end
        if started then args[#args + 1] = word end
        return args
    end
    function shell.dir() return directory end
    function shell.resolve(path)
        if type(path) ~= 'string' then error('Expected a path', 2) end
        return env.fs.combine(path:sub(1, 1) == '/' and '' or directory, path)
    end
    function shell.setDir(path)
        path = shell.resolve(path)
        if not env.fs.isDir(path) then error('Not a directory: ' .. path, 2) end
        directory = path
    end
    function shell.path() return searchPath end
    function shell.setPath(path) searchPath = assert(path) end
    function shell.setAlias(alias, program) aliases[alias] = program end
    function shell.clearAlias(alias) aliases[alias] = nil end
    function shell.aliases() local res = {} for k, v in pairs(aliases) do res[k] = v end return res end
    function shell.getRunningProgram() return running[#running] end
    function shell.exit() exiting = true end
    function shell.resolveProgram(name)
        name = aliases[name] or name
        local function file(path) return env.fs.exists(path) and not env.fs.isDir(path) end
        if name:find('/', 1, true) then
            local path = shell.resolve(name)
            if file(path) then return path end
            if file(path .. '.lua') then return path .. '.lua' end
        else
            for path in searchPath:gmatch('[^:]+') do
                local candidate = env.fs.combine(shell.resolve(path), name)
                if file(candidate) then return candidate end
                if file(candidate .. '.lua') then return candidate .. '.lua' end
            end
        end
    end
    function shell.programs(includeHidden)
        local names = {}
        for name in pairs(builtins) do names[name] = true end
        for path in searchPath:gmatch('[^:]+') do
            path = shell.resolve(path)
            if env.fs.isDir(path) then
                for _, name in ipairs(env.fs.list(path)) do
                    if not env.fs.isDir(env.fs.combine(path, name)) and (includeHidden or name:sub(1, 1) ~= '.') then
                        names[name:gsub('%.lua$', '')] = true
                    end
                end
            end
        end
        local res = {} for name in pairs(names) do res[#res + 1] = name end table.sort(res) return res
    end
    local completions = {}
    function shell.setCompletionFunction(program, fn) completions[program] = fn end
    function shell.getCompletionInfo() return completions end
    function shell.complete(line)
        local res = {}
        for _, name in ipairs(shell.programs()) do if name:sub(1, #line) == line then res[#res + 1] = name:sub(#line + 1) .. ' ' end end
        return res
    end
    local function execute(program, ...)
        program = aliases[program] or program
        local args = {...}
        local path = shell.resolveProgram(program)
        if path then
            local target = setmetatable({shell = shell, arg = args}, {__index = env})
            target._G, args[0] = target, path
            local fn, reason = env.loadfile(path, 't', target)
            if not fn then error(reason, 2) end
            running[#running + 1] = path
            local ok, result = pcall(fn, unpack(args))
            running[#running] = nil
            if not ok then error(result, 2) end
            return result ~= false
        end
        if builtins[program] then return builtins[program](unpack(args)) ~= false end
        error('No such program: ' .. tostring(program), 2)
    end
    function shell.execute(program, ...)
        local ok, result = pcall(execute, program, ...)
        if not ok then env.printError(result) return false end
        return result
    end
    function shell.run(...)
        local ok, args = pcall(words, table.concat({...}, ' '))
        if not ok then env.printError(args) return false end
        if #args == 0 then return true end
        return shell.execute(unpack(args))
    end
    builtins.ls = function(path) env.print(table.concat(env.fs.list(shell.resolve(path or '.')), '  ')) end
    builtins.cd = function(path) shell.setDir(path or '/') end
    builtins.pwd = function() env.print('/' .. directory) end
    builtins.clear = function() env.term.clear() env.term.setCursorPos(1, 1) end
    builtins.mkdir = function(path) assert(path, 'Usage: mkdir path') env.fs.makeDir(shell.resolve(path)) end
    builtins.rm = function(path) assert(path, 'Usage: rm path') env.fs.delete(shell.resolve(path)) end
    builtins.cp = function(source, target) assert(source and target, 'Usage: cp source destination') env.fs.copy(shell.resolve(source), shell.resolve(target)) end
    builtins.mv = function(source, target) assert(source and target, 'Usage: mv source destination') env.fs.move(shell.resolve(source), shell.resolve(target)) end
    builtins.type = function(path)
        local file, reason = env.fs.open(shell.resolve(assert(path, 'Usage: type path')), 'r')
        if not file then error(reason, 2) end
        local source = file.readAll() file.close() env.print(source)
    end
    builtins.wget = function(url, path)
        assert(url and path, 'Usage: wget URL path')
        local response, reason = env.http.get(url) if not response then error(reason, 2) end
        local source = response.readAll() response.close()
        local file, err = env.fs.open(shell.resolve(path), 'w') if not file then error(err, 2) end
        file.write(source) file.close() env.print('Saved to ' .. path)
    end
    builtins.pastebin = function(action, id, path, ...)
        if action == 'run' then return env.pastebin.run(id, path, ...) end
        assert(action == 'get' and id and path, 'Usage: pastebin get ID path | pastebin run ID')
        local target = shell.resolve(path)
        assert(not env.fs.exists(target), 'File already exists')
        local source = download(id)
        local file, reason = env.fs.open(target, 'w') if not file then error(reason, 2) end
        file.write(source) file.close() env.print('Saved to ' .. path)
    end
    builtins.edit = function(path)
        path = shell.resolve(assert(path, 'Usage: edit path'))
        env.print('Enter replacement text. A single . saves; .cancel cancels.')
        local lines = {}
        while true do
            local line = env.read()
            if line == '.cancel' then return end
            if line == '.' then break end
            lines[#lines + 1] = line
        end
        local file, reason = env.fs.open(path, 'w') if not file then error(reason, 2) end
        file.write(table.concat(lines, '\n')) file.close()
    end
    builtins.lua = function()
        env.print('LuaJ interactive prompt. Type exit to return.')
        while true do
            env.write('lua> ') local line = env.read()
            if line == 'exit' then return end
            local fn, reason = compile('return ' .. line, '=stdin')
            if not fn then fn, reason = compile(line, '=stdin') end
            if not fn then env.printError(reason)
            else local ok, res = pcall(fn) if not ok then env.printError(res) elseif res ~= nil then env.print(res) end end
        end
    end
    builtins.help = function() env.print('GizmosOS programs: ' .. table.concat(shell.programs(), ', ')) end
    builtins.programs = builtins.help
    builtins.exit = shell.exit
    builtins.reboot = function() directory = '' env.term.clear() env.term.setCursorPos(1, 1) end
    builtins.shutdown = shell.exit
    env.shell = shell
    env.gizmosOS = {version = function() return 'GizmosOS 1.0 (LuaJ)' end}
    env.gizmosOS.boot = function(source, path)
        env.print(env.gizmosOS.version())
        if source and source ~= '' then
            local fn, reason
            if type(source) == 'function' then fn = source else fn, reason = compile(source, '@' .. (path or 'preview')) end
            if fn then local ok, err = pcall(fn) if not ok then env.printError(err) end else env.printError(reason) end
        end
        exiting = false
        while not exiting do
            env.write('/' .. directory .. '> ')
            local ok, line = pcall(env.read, nil, history, shell.complete)
            if ok and line and line ~= '' then history[#history + 1] = line shell.run(line)
            elseif not ok then env.printError(line) end
        end
    end
end
