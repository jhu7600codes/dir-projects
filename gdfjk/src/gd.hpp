#pragma once
#include <cstdint>
#include <functional>
#include <string>
#include <vector>

struct Song {
    std::string path, title, artist, source, url;
    int id = 0;
    std::string key;       // file name in the song cache
    double offset = 0;     // where in the song the level starts, seconds
    std::string label() const { return artist.empty() ? title : artist + " - " + title; }
};
struct OfficialLevel { int id; const char *name, *artist, *file; };
const std::vector<OfficialLevel>& officialLevels();

namespace gd {
using Status = std::function<void(const std::string&)>;
std::string dataDir();
std::vector<std::string> gameDirs();
std::vector<std::string> findMacros(const std::vector<std::string>& extra);

// finds and downloads the song of a macro. empty path = needs to be picked by hand, `why` says what happened
Song autoSong(uint32_t levelId, const std::string& levelName, std::string& why, const Status&);
std::vector<Song> search(const std::string& query, std::string& why, const Status&);
bool fetch(Song&, std::string& why, const Status&);

// parsing, split out for the tests
std::vector<std::string> split(const std::string&, const std::string& sep);
std::string field(const std::string& robtop, const std::string& key, const std::string& sep);
Song parseSong(const std::string& robtop);
double levelOffset(const std::string& encodedLevel);
// looks a level up in a decoded gd save. by id, or by name when the macro has no id
struct SavedLevel { int custom = 0, track = 0; double offset = 0; };
bool findInSave(const std::string& save, uint32_t id, const std::string& name, SavedLevel&);
std::string decodeSave(std::string data);
}
