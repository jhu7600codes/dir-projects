#pragma once
#include <cstdint>
#include <string>
#include <vector>

struct Input {
    uint64_t frame = 0;
    int button = 1;  // 1 jump, 2 left, 3 right
    bool p2 = false, down = false;
};

struct Macro {
    std::string path, levelName, author, bot;
    uint32_t levelId = 0;
    double fps = 240;
    bool platformer = false;
    int format = 0;  // 1 = gdr (msgpack or json), 2 = gdr2 (binary)
    std::vector<Input> inputs;
    double length() const { return inputs.empty() ? 0 : inputs.back().frame / fps; }
};

// both throw std::runtime_error with a message that can be shown to the player
Macro parseMacro(const std::vector<uint8_t>& data);
Macro loadMacro(const std::string& path);
