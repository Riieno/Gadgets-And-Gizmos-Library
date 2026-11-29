local host, previous = ...
local persistent = {}
for name, value in pairs(previous) do persistent[name] = value end
for _, name in ipairs({'exists', 'isDir', 'isReadOnly', 'list', 'getSize', 'getDrive', 'getCapacity', 'getFreeSpace', 'makeDir', 'delete', 'move', 'copy', 'open'}) do
    persistent[name] = function(value, ...)
        value = previous.combine('', value)
        if value == 'rom' or value:sub(1, 4) == 'rom/' or not host.storage('available') then
            return previous[name](value, ...)
        end
        return host.storage(name, value, ...)
    end
end
fs = persistent
io.open = fs.open
