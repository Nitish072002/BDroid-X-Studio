// Run with Node 18+. A small DOM and renderer double exercise the real event handlers.
'use strict';
const assert = require('node:assert/strict');
const path = require('node:path');
const fs = require('node:fs');
const vm = require('node:vm');
const viewer = path.resolve(__dirname, '../../main/assets/spine-viewer');
const names = ['A_cut', 'A_cut_v2', 'A_cut_v3', 'bulb', 'B_cut', 'B_cut_v2', 'B_cut_v3',
               'loop', 'loop_2', 'loop_2_v2', 'loop_2_v3', 'loop_v2', 'loop_v3'];

function element() {
    const classes = new Set();
    return {
        children: [], value: 1,
        append(...children) { this.children.push(...children); },
        appendChild(child) { this.append(child); },
        setAttribute(key, value) { this[key] = value; },
        removeAttribute(key) { delete this[key]; },
        classList: {
            add(key) { classes.add(key); },
            toggle(key, on) { if (on) classes.add(key); else classes.delete(key); },
            contains(key) { return classes.has(key); }
        },
        addEventListener(event, callback) { this[event] = () => callback({target: this}); }
    };
}

function open(legacy, saved, tracks = names) {
    const ids = {};
    const document = {
        addEventListener() {}, createElement: element, createTextNode: s => s,
        getElementById(id) { return ids[id] || (ids[id] = element()); }
    };
    const playback = [];
    const stage = {children: [], removeChildren() { this.children = []; },
        addChild(child) { this.children.push(child); }};
    class Spine {
        constructor(data) {
            this.spineData = data;
            this.position = {set() {}};
            this.state = {setAnimation(index, name, loop) { playback.push(name); }};
        }
    }
    const PIXI = {Application: class { constructor() { this.stage = stage; } }, spine: {Spine}};
    const location = {search: saved === undefined ? '' : '?choices=' + encodeURIComponent(JSON.stringify(saved))};
    const context = vm.createContext({document, window:{location}, PIXI, spine:{Spine}, console,
        URLSearchParams, setTimeout, clearTimeout, encodeURIComponent});
    for (const filename of ['js/util.js','js/cut-choices.js',legacy ? 'preview_renderer_legacy.js' : 'preview_renderer.js']) {
        vm.runInContext(fs.readFileSync(path.join(viewer, filename),'utf8'), context);
    }
    const data = {skins: [{name: 'default'}], animations: tracks.map(name => ({name, duration: 5}))};
    if (legacy) context.onLoaded(null, {rig:{spineData:data}});
    else context.showSkeleton(data);
    const button = ids['use-cut'];
    const status = () => ids['cut-status'].textContent;
    const click = name => {
        ids.animations.children[tracks.indexOf(name)].children[0].click();
        assert.equal(playback.at(-1), name);
    };
    const select = (base, name, success = true) => {
        click(name);
        assert.equal(button.disabled, false);
        assert.equal(button.textContent, 'Use ' + name + ' in game');
        button.click();
        const url = new URL(location.href);
        assert.equal(url.protocol, 'bdroid-cut:');
        assert.equal(url.hostname, 'use');
        assert.equal(url.searchParams.get('base'), base);
        assert.equal(url.searchParams.get('track'), name);
        context.window.studioCuts.saved(success);
        if (success) assert.equal(status(), 'Next repack · '+name);
    };
    return {select, click, ids, button, status, playback, location};
}

for (const legacy of [false,true]) {
    const v = open(legacy, {});
    assert.equal(v.playback[0], 'A_cut');
    v.click('A_cut_v2');
    assert.equal(v.status(), 'Next repack · A_cut');
    assert.equal(v.location.href, undefined);
    v.select('A_cut','A_cut_v2');
    assert(v.ids.animations.children[1].children[1].classList.contains('cut-saved'));
    v.click('B_cut');
    assert.equal(v.status(), 'Next repack · B_cut');
    v.click('bulb');
    assert(v.ids['cut-choices'].hidden);
    const reload = open(legacy, {A_cut:'A_cut_v2'});
    assert.equal(reload.playback[0], 'A_cut_v2');
    reload.select('A_cut', 'A_cut_v3', false);
    assert.equal(reload.status(), 'Next repack · A_cut_v2');
    reload.select('A_cut', 'A_cut_v3');
    reload.select('B_cut', 'B_cut_v2');
    reload.select('A_cut', 'A_cut');
    reload.click('B_cut');
    assert.equal(reload.status(), 'Next repack · B_cut_v2');
    reload.select('loop_2','loop_2_v2');
    assert(open(legacy, undefined).ids['cut-choices'].hidden);
    assert(open(legacy, {}, ['idle','idle2','idle_v3_missing']).ids['cut-choices'].hidden);
    open(legacy, {}, ['A cut + ✧', 'A cut + ✧V2']).select('A cut + ✧', 'A cut + ✧V2');
    console.log((legacy ? '4.1' : '4.2')+' preview controls passed');
}
