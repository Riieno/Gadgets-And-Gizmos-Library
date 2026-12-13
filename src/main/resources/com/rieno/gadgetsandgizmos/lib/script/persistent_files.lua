local host, previous = ...
local persistent = {}
for name, value in pairs(previous) do persistent[name] = value end
for _, name in ipairs({'exists', 'isDir', 'isReadOnly', 'list', 'getSize', 'getDrive', 'getCapacity', 'getFreeSpace', 'makeDir', 'delete', 'move', 'copy', 'open'}) do
    persistent[name] = function(value, ...)
        value = previous.combine('', value)
        local available = host.storage('available')
        local rom = value == 'rom' or value:sub(1, 4) == 'rom/'
        if not available or rom and not host.storage('exists', 'rom') then
            return previous[name](value, ...)
        end
        return host.storage(name, value, ...)
    end
end
fs = persistent
io.open = fs.open
