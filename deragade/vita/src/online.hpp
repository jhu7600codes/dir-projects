// port of core/online/LevelApi.kt over libcurl
#pragma once
#include "progress.hpp"
#include <condition_variable>
#include <deque>
#include <mutex>
#include <thread>

namespace drg {

struct OnlineLevel { std::string id, name, creator, style; double bpm = 130; int bars = 16, color = 0, plays = 0, likes = 0; };

template <class T> struct Res { bool ok = false; T value{}; std::string error; };

class LevelApi {
public:
    static const char* BASE;
    static const char* KEY;
    explicit LevelApi(Store& store);
    ~LevelApi();
    std::string device();
    std::string creatorName() { return store_.getString("creator_name", ""); }
    void setCreatorName(const std::string& v) { store_.putString("creator_name", v.substr(0, 20)); }
    bool canDelete(const std::string& id) { return !store_.getString("tok_" + id, "").empty(); }

    void list(const std::string& sort, const std::string& search, int page, std::function<void(Res<std::vector<OnlineLevel>>)> done);
    void mine(std::function<void(Res<std::vector<OnlineLevel>>)> done);
    void get(const std::string& id, std::function<void(Res<CustomLevel>)> done);
    void play(const std::string& id);
    void like(const std::string& id, std::function<void(Res<int>)> done);
    void upload(const CustomLevel& l, std::function<void(Res<std::string>)> done);
    void remove(const std::string& id, std::function<void(Res<bool>)> done);
    /** pem file with root certs (the vita has no system store) */
    static std::string caFile;

private:
    Store& store_;
    std::mutex m_;
    std::condition_variable cv_;
    std::deque<std::function<void()>> jobs_;
    bool stop_ = false;
    std::thread worker_;
    bool started_ = false;
    void startWorker();
    void async(std::function<void()> job);
    bool call(const std::string& fn, const JVal& args, JVal& out, std::string& err);
    std::string randomHex(int n);
    std::vector<OnlineLevel> rows(const JVal& v);
};

} // namespace drg
