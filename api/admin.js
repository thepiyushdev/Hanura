const crypto = require('crypto');
const { supabase, tgApi, reviewTaskProof, reviewWithdrawal } = require('./_lib');

function isValidPassword(provided) {
  const expected = String(process.env.ADMIN_PASSWORD || '');
  if (!expected) return { ok: false, status: 500, error: 'ADMIN_PASSWORD is not set in Vercel Environment Variables.' };
  const a = Buffer.from(String(provided || ''));
  const b = Buffer.from(expected);
  if (a.length !== b.length || !crypto.timingSafeEqual(a, b)) {
    return { ok: false, status: 401, error: 'Wrong password.' };
  }
  return { ok: true };
}

module.exports = async (req, res) => {
  res.setHeader('Content-Type', 'application/json');
  if (req.method !== 'POST') return res.status(405).json({ error: 'Method not allowed' });

  const pass = req.headers['x-admin-password'] || req.body?.password || '';
  const auth = isValidPassword(pass);
  if (!auth.ok) return res.status(auth.status).json({ error: auth.error });

  const action = req.body?.action || 'dashboard';
  const appUrl = process.env.APP_URL || `https://${req.headers.host}`;

  try {
    if (action === 'login') {
      return res.json({ ok: true });
    }

    if (action === 'dashboard') {
      const [uRes, tRes, pRes, wRes, sRes] = await Promise.all([
        supabase.from('tg_users').select('tg_id, first_name, username, coins, gems, created_at').order('created_at', { ascending: false }).limit(500),
        supabase.from('tg_tasks').select('*').order('created_at', { ascending: false }),
        supabase.from('tg_user_tasks').select('*, tg_tasks(title, step1_coins, step2_coins), tg_users(first_name, username)').in('status', ['review_ss1', 'review_ss2']).order('created_at', { ascending: true }),
        supabase.from('tg_withdrawals').select('*, tg_users(first_name, username)').eq('status', 'pending').order('created_at', { ascending: true }),
        supabase.from('tg_settings').select('value').eq('key', 'adsgram_block_id').maybeSingle()
      ]);

      const err = uRes.error || tRes.error || pRes.error || wRes.error || sRes.error;
      if (err) return res.status(500).json({ error: 'Database error: ' + err.message });

      const users = uRes.data || [];
      return res.json({
        stats: {
          users: users.length,
          totalCoins: users.reduce((s, x) => s + (x.coins || 0), 0),
          pendingProofs: (pRes.data || []).length,
          pendingWithdrawals: (wRes.data || []).length
        },
        usersList: users,
        tasks: tRes.data || [],
        proofs: pRes.data || [],
        withdrawals: wRes.data || [],
        blockId: sRes.data?.value || ''
      });
    }

    if (action === 'broadcast') {
      const text = String(req.body.message || '').trim();
      const withBtn = req.body.includeButton !== false;
      if (!text) return res.status(400).json({ error: 'Message cannot be empty.' });

      const { data: allUsers, error } = await supabase.from('tg_users').select('tg_id');
      if (error) return res.status(500).json({ error: error.message });

      const list = allUsers || [];
      const markup = withBtn ? { inline_keyboard: [[{ text: 'Start Earning Now', web_app: { url: appUrl } }]] } : undefined;

      let sent = 0, failed = 0;
      for (let i = 0; i < list.length; i += 20) {
        const chunk = list.slice(i, i + 20);
        const results = await Promise.all(
          chunk.map((u) =>
            tgApi('sendMessage', {
              chat_id: u.tg_id,
              text,
              ...(markup ? { reply_markup: markup } : {})
            })
          )
        );
        results.forEach((r) => { if (r && r.ok) sent++; else failed++; });
      }
      return res.json({ ok: true, sent, failed, total: list.length });
    }

    if (action === 'dm_user') {
      const targetId = String(req.body.targetId || '').trim();
      const text = String(req.body.message || '').trim();
      const withBtn = req.body.includeButton !== false;
      if (!targetId || !text) return res.status(400).json({ error: 'Enter both User ID and message.' });

      const markup = withBtn ? { inline_keyboard: [[{ text: 'Open Hanura', web_app: { url: appUrl } }]] } : undefined;
      const r = await tgApi('sendMessage', {
        chat_id: targetId,
        text,
        ...(markup ? { reply_markup: markup } : {})
      });
      if (!r || !r.ok) {
        return res.status(400).json({ error: r?.description || 'Message failed (user may have blocked the bot).' });
      }
      return res.json({ ok: true });
    }

    if (action === 'add_task') {
      const { title, link, rules, step1_coins, step2_coins } = req.body;
      if (!title || !link || !rules) return res.status(400).json({ error: 'Fill title, link, and rules.' });
      const { error } = await supabase.from('tg_tasks').insert({
        title: title.trim(),
        link: link.trim(),
        rules: rules.trim(),
        step1_coins: Number(step1_coins) || 50,
        step2_coins: Number(step2_coins) || 100,
        active: true
      });
      if (error) return res.status(500).json({ error: error.message });
      return res.json({ ok: true });
    }

    if (action === 'toggle_task') {
      await supabase.from('tg_tasks').update({ active: !!req.body.active }).eq('id', req.body.taskId);
      return res.json({ ok: true });
    }

    if (action === 'review_proof') {
      const result = await reviewTaskProof(req.body.utId, Number(req.body.step), !!req.body.approve);
      return res.json(result);
    }

    if (action === 'review_wd') {
      const result = await reviewWithdrawal(req.body.wdId, !!req.body.approve);
      return res.json(result);
    }

    if (action === 'save_block') {
      await supabase.from('tg_settings').upsert({
        key: 'adsgram_block_id',
        value: String(req.body.blockId || '').trim()
      });
      return res.json({ ok: true });
    }

    return res.status(400).json({ error: 'Unknown action.' });
  } catch (err) {
    console.error(err);
    return res.status(500).json({ error: err.message || 'Server error' });
  }
};
