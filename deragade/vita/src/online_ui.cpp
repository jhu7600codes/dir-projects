// port of core/ui/OnlineScreen.kt
#include "ui.hpp"

namespace drg {

void OnlineScreen::opened() { if (rows.empty() && !loading) reload(); }

void OnlineScreen::reload() { rows.clear(); page = 0; more = true; gen++; loading = false; load(); }

void OnlineScreen::load() {
    if (loading || !more) return;
    loading = true; error.clear();
    int myGen = gen;
    auto done = [this, myGen](Res<std::vector<OnlineLevel>> res) {
        ui.post([this, myGen, res] {
            if (myGen != gen) return;
            loading = false;
            if (res.ok) { rows.insert(rows.end(), res.value.begin(), res.value.end()); more = tab != "mine" && res.value.size() >= 20; page++; }
            else error = res.error.empty() ? "can't reach the server" : res.error;
        });
    };
    if (tab == "mine") ui.api.mine(done); else ui.api.list(tab, search, page, done);
}

void OnlineScreen::draw(Gfx& c) {
    Kit& kit = ui.kit;
    float w = kit.w, h = kit.h, s = kit.s, top = s * 0.47f, rowH = s * 0.17f;
    ui.maxScroll = std::max(0.0f, rows.size() * rowH + s * 0.2f - (h - top));
    ui.scroll = clampv(ui.scroll, 0.0f, ui.maxScroll);
    c.save(); c.clipRect(0, top, w, h);
    float y = top - ui.scroll;
    for (auto& o : rows) {
        if (y + rowH > top && y < h) {
            Color cl = Palette::colors[clampv(o.color, 0, 7)];
            RectF r(w * 0.05f, y, w * 0.95f, y + rowH * 0.88f);
            kit.panel(c, r, cl, 0.07f);
            kit.label(c, o.name, r.left + s * 0.04f, r.top + rowH * 0.36f, kit.fit(c, o.name, s * 0.045f, r.width() * 0.62f), col::WHITE, Align::LEFT);
            kit.label(c, "by " + o.creator + " - " + std::to_string(o.bars) + " bars - " + std::to_string(int(o.bpm)) + " bpm", r.left + s * 0.04f, r.top + rowH * 0.66f,
                      s * 0.027f, kit.alpha(col::WHITE, 0.55f), Align::LEFT);
            Art::icon(c, Art::Icon::HEART, r.right - s * 0.2f, r.centerY(), s * 0.04f, kit.pink);
            kit.label(c, std::to_string(o.likes), r.right - s * 0.17f, r.centerY() + s * 0.012f, s * 0.032f, col::WHITE, Align::LEFT);
            Art::icon(c, Art::Icon::PLAY, r.right - s * 0.09f, r.centerY(), s * 0.035f, kit.cyan);
            kit.label(c, std::to_string(o.plays), r.right - s * 0.06f, r.centerY() + s * 0.012f, s * 0.032f, col::WHITE, Align::LEFT);
            OnlineLevel ol = o;
            kit.tap(r, true, [this, ol] { openDetail(ol); });
        }
        y += rowH;
    }
    float fy = y + s * 0.05f;
    if (loading) kit.label(c, "loading...", w / 2, fy, s * 0.035f, kit.dim);
    else if (!error.empty()) {
        kit.wrap(c, error, w / 2, fy, w * 0.8f, s * 0.032f, kit.pink);
        kit.chip(c, RectF(w * 0.3f, fy + s * 0.06f, w * 0.7f, fy + s * 0.13f), "try again", kit.cyan, false, true, true, [this] { more = true; load(); });
    } else if (rows.empty()) kit.label(c, tab == "mine" ? "you haven't uploaded anything yet" : "no levels here yet", w / 2, fy, s * 0.034f, kit.dim);
    else if (more) kit.chip(c, RectF(w * 0.3f, fy - s * 0.03f, w * 0.7f, fy + s * 0.05f), "load more", kit.cyan, false, true, true, [this] { load(); });
    c.restore();

    kit.header(c, "online", "levels from everyone", [this] { ui.go(Screen::TITLE, true); });
    const char* tabs[] = {"recent", "popular", "mine"};
    float tw = w * 0.84f / 3;
    for (int i = 0; i < 3; i++) {
        std::string t = tabs[i];
        kit.chip(c, RectF(w * 0.08f + i * tw + 4, s * 0.29f, w * 0.08f + (i + 1) * tw - 4, s * 0.36f), t, kit.violet, tab == t, true, false, [this, t] { if (tab != t) { tab = t; reload(); } });
    }
    RectF sr(w * 0.08f, s * 0.38f, w * 0.92f, s * 0.45f);
    kit.chip(c, sr, search.empty() ? "search names and creators" : "search: " + search, kit.cyan, !search.empty(), true, false, [this] {
        ui.entry.reset(new TextEntry("search", search, 24, [this](std::string v) { search = v; if (tab == "mine") tab = "recent"; reload(); }));
    });
    Art::icon(c, Art::Icon::SEARCH, sr.left + s * 0.05f, sr.centerY(), s * 0.035f, kit.cyan);
}

void OnlineScreen::openDetail(const OnlineLevel& o) {
    current = std::make_shared<OnlineLevel>(o);
    currentLevel.reset();
    ui.go(Screen::ONLINE_DETAIL);
    std::string id = o.id;
    ui.api.get(id, [this, id](Res<CustomLevel> res) {
        ui.post([this, id, res] {
            if (!current || current->id != id) return;
            if (res.ok) currentLevel = std::make_shared<CustomLevel>(res.value);
            else ui.toast("couldn't load level", res.error);
        });
    });
}

void OnlineScreen::drawDetail(Gfx& c) {
    if (!current) { ui.go(Screen::ONLINE, true); return; }
    Kit& kit = ui.kit;
    OnlineLevel& o = *current;
    float w = kit.w, s = kit.s;
    Color cl = Palette::colors[clampv(o.color, 0, 7)];
    kit.header(c, "level", "", [this] { ui.go(Screen::ONLINE, true); });
    float y = s * 0.42f;
    kit.label(c, o.name, w / 2, y, kit.fit(c, o.name, s * 0.08f, w * 0.9f), cl);
    y += s * 0.07f;
    kit.label(c, "by " + o.creator, w / 2, y, s * 0.04f, kit.alpha(col::WHITE, 0.7f));
    y += s * 0.1f;
    std::pair<std::string, std::string> stats[] = {{std::to_string(o.plays), "plays"}, {std::to_string(o.likes), "likes"}, {std::to_string(o.bars), "bars"}, {std::to_string(int(o.bpm)), "bpm"}};
    float cw = w * 0.84f / 4;
    for (int i = 0; i < 4; i++) {
        float cx = w * 0.08f + cw * (i + 0.5f);
        kit.label(c, stats[i].first, cx, y, s * 0.06f, col::WHITE);
        kit.label(c, stats[i].second, cx, y + s * 0.045f, s * 0.028f, kit.dim);
    }
    y += s * 0.12f;
    kit.label(c, currentLevel ? std::to_string(currentLevel->events.size()) + " events - music: " + currentLevel->style : "downloading...", w / 2, y, s * 0.03f, kit.dim);
    y += s * 0.06f;
    float left = w * 0.1f, right = w * 0.9f;
    kit.shard(c, RectF(left, y, right, y + s * 0.14f), "play", kit.cyan, int(Art::Icon::PLAY), "", currentLevel != nullptr, 0, false, [this] {
        if (!currentLevel) return;
        ui.api.play(current->id);
        ui.returnTo = Screen::ONLINE_DETAIL;
        auto lv = *currentLevel;
        ui.playNow([this, lv] { ui.session.startCustom(lv); });
    });
    y += s * 0.17f;
    likeButton(c, RectF(left, y, right, y + s * 0.14f));
    y += s * 0.17f;
    if (ui.api.canDelete(o.id)) {
        kit.shard(c, RectF(left, y, right, y + s * 0.12f), "delete from online", kit.pink, int(Art::Icon::TRASH), "only you can do this", true, 0, false, [this] {
            ui.entry.reset(new TextEntry("type DELETE to remove it", "", 6, [this](std::string v) {
                if (v != "DELETE" || !current) return;
                auto o = *current;
                ui.api.remove(o.id, [this, o](Res<bool> res) {
                    ui.post([this, o, res] {
                        if (res.ok && res.value) {
                            ui.toast("deleted", o.name);
                            rows.erase(std::remove_if(rows.begin(), rows.end(), [&](const OnlineLevel& r) { return r.id == o.id; }), rows.end());
                            for (auto& l : ui.session.levels.all()) if (l.onlineId == o.id) { auto x = l; x.onlineId.clear(); ui.session.levels.save(x); }
                            ui.go(Screen::ONLINE, true);
                        } else ui.toast("couldn't delete", res.error);
                    });
                });
            }));
        });
    }
}

void OnlineScreen::likeButton(Gfx& c, const RectF& r) {
    if (!current) return;
    auto o = current;
    bool done = liked.count(o->id) > 0;
    ui.kit.shard(c, r, done ? "liked" : "like", ui.kit.pink, int(Art::Icon::HEART), std::to_string(o->likes) + " likes", !done, 0, false, [this, o] {
        liked.insert(o->id);
        ui.api.like(o->id, [this, o](Res<int> res) {
            ui.post([this, o, res] { if (res.ok) o->likes = res.value; else { liked.erase(o->id); ui.toast("couldn't like", res.error); } });
        });
    });
}

} // namespace drg
