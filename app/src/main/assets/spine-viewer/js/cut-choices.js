// The active radio button only controls playback. Only a deliberate tap on
// the orange button changes the recipe for the next repack.
window.studioCuts = (() => {
    const panel = document.getElementById('cut-choices');
    const action = document.getElementById('use-cut');
    const status = document.getElementById('cut-status');
    const hint = document.getElementById('cut-hint');
    const families = new Map();
    const chosen = new Map();
    const rows = new Map();
    let current, pending, timeout;
    let stale = false;
    let feedback = '';

    function refresh() {
        const base = families.get(current);
        panel.hidden = !base;
        if (!base) return;
        const next = chosen.get(base) || base;
        const same = current === next;
        status.textContent = 'Next repack · ' + next;
        action.disabled = !!pending || same;
        action.textContent = pending ? 'Saving…' : same
            ? (next === base ? 'Using default' : 'Saved for repack')
            : 'Use ' + current + ' in game';
        hint.textContent = feedback || (stale
            ? 'File changed. Choose again or reset in mod details.'
            : 'Repack and copy this mod to apply.');
        hint.classList.toggle('error', stale || !!feedback);
        for (const [name, label] of rows) {
            const selected = chosen.get(families.get(name)) === name;
            label.classList.toggle('cut-saved', selected);
            if (selected) label.setAttribute('aria-label', name + ', saved for repack');
            else label.removeAttribute('aria-label');
        }
    }

    function saved(ok) {
        if (!pending) return;
        clearTimeout(timeout);
        if (ok) {
            if (pending.track === pending.base) chosen.delete(pending.base);
            else chosen.set(pending.base, pending.track);
            stale = false;
        }
        pending = null;
        feedback = ok ? '' : 'Could not save. Reopen the preview and try again.';
        refresh();
    }

    action.addEventListener('click', () => {
        const base = families.get(current);
        if (!base || pending || current === (chosen.get(base) || base)) return;
        pending = {base, track: current};
        refresh();
        timeout = setTimeout(() => saved(false), 4000);
        window.location.href = 'bdroid-cut://use?base=' + encodeURIComponent(base)
            + '&track=' + encodeURIComponent(current);
    });

    function start(animations) {
        families.clear();
        rows.clear();
        chosen.clear();
        panel.hidden = true;
        const first = animations.length ? animations[0].name : null;
        const raw = new URLSearchParams(window.location.search).get('choices');
        if (!raw) return first;
        const names = new Set(animations.map(a => a.name));
        for (const name of names) {
            const match = /^(.+?)_?[vV][0-9]{1,4}$/.exec(name);
            if (!match || !names.has(match[1]) || match[1].length > 200) continue;
            families.set(name, match[1]);
            families.set(match[1], match[1]);
        }
        const data = JSON.parse(raw);
        stale = data === null;
        for (const [base, track] of Object.entries(data || {})) {
            if (families.get(track) === base && base !== track) chosen.set(base, track);
        }
        return chosen.get(families.get(first)) || first;
    }

    function show(name) {
        current = name;
        feedback = '';
        refresh();
    }

    return {start, show, saved, row(name, label) { rows.set(name, label); }};
})();
