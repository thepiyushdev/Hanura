const {
  supabase,
  STEP1_MS,
  COOLDOWN_MS,
  STEP2_MS,
  randTarget,
  makeQuiz,
  verifyInitData,
  tgApi,
  reviewTaskProof,
  reviewWithdrawal
} = require('./_lib');

const REDEEM_TIERS = {
  10: 1000,
  25: 2500,
  50: 5000
};

async function getOrCreateUser(tgUser) {
  const tgId = Number(tgUser.id);
  const { data: existing } = await supabase.from('tg_users').select('*').eq('tg_id', tgId).maybeSingle();
  if (existing) {
    if (!existing.quiz_data) {
      const quiz = makeQuiz();
      const { data: updated } = await supabase
        .from('tg_users')
        .update({ quiz_data: quiz })
        .eq('tg_id', tgId)
        .select('*')
        .single();
      return updated || { ...existing, quiz_data: quiz };
    }
    return existing;
  }

  const fresh = {
    tg_id: tgId,
    username: tgUser.username || '',
    first_name: tgUser.first_name || 'Player',
    gems: 0,
    gems_target: randTarget(),
    coins: 0,
    quiz_data: makeQuiz()
  };
  const { data: inserted } = await supabase.from('tg_users').insert(fresh).select('*').single();
  return inserted || fresh;
}

module.exports = async (req, res) => {
  res.setHeader('Content-Type', 'application/json');
  if (req.method !== 'POST') return res.status(405).json({ error: 'Method not allowed' });

  const initData = req.headers['x-tg-init-data'] || req.body?.initData;
  const tgUser = verifyInitData(initData);
  if (!tgUser) return res.status(401).json({ error: 'Please open Hanura inside Telegram.' });

  const action = req.body?.action || 'state';
  const isAdmin = String(tgUser.id) === String(process.env.ADMIN_ID);

  try {
    const user = await getOrCreateUser(tgUser);

    if (action === 'state') {
      const now = Date.now();
      const [tasksRes, myRes, wdRes, setRes] = await Promise.all([
        supabase.from('tg_tasks').select('*').eq('active', true).order('created_at', { ascending: false }),
        supabase.from('tg_user_tasks').select('*, tg_tasks(title, link, rules, step1_coins, step2_coins)').eq('tg_id', user.tg_id).order('created_at', { ascending: false }),
        supabase.from('tg_withdrawals').select('*').eq('tg_id', user.tg_id).order('created_at', { ascending: false }).limit(20),
        supabase.from('tg_settings').select('value').eq('key', 'adsgram_block_id').maybeSingle()
      ]);

      const myTasks = (myRes.data || []).map((ut) => {
        const t = ut.tg_tasks || { title: 'Task', link: '', rules: '', step1_coins: 50, step2_coins: 100 };
        let step1Left = 0, cooldownLeft = 0, step2Left = 0;
        if (ut.status === 'step1_running' && ut.step1_started_at) {
          step1Left = Math.max(0, STEP1_MS - (now - new Date(ut.step1_started_at).getTime()));
        }
        if (ut.status === 'cooldown_3h' && ut.step1_approved_at) {
          cooldownLeft = Math.max(0, COOLDOWN_MS - (now - new Date(ut.step1_approved_at).getTime()));
        }
        if (ut.status === 'step2_running' && ut.step2_started_at) {
          step2Left = Math.max(0, STEP2_MS - (now - new Date(ut.step2_started_at).getTime()));
        }
        return {
          id: ut.id,
          task_id: ut.task_id,
          status: ut.status,
          title: t.title,
          link: t.link,
          rules: t.rules,
          step1_coins: t.step1_coins,
          step2_coins: t.step2_coins,
          step1Left,
          cooldownLeft,
          step2Left
        };
      });

      const inProgressIds = new Set(myTasks.filter((x) => x.status !== 'completed').map((x) => x.task_id));
      const availableTasks = (tasksRes.data || []).filter((t) => !inProgressIds.has(t.id));

      return res.json({
        user: {
          tg_id: user.tg_id,
          first_name: user.first_name,
          username: user.username,
          gems: user.gems,
          gems_target: user.gems_target,
          coins: user.coins,
          isAdmin
        },
        quiz: {
          q: user.quiz_data.q,
          options: user.quiz_data.options,
          solved: !!user.quiz_data.solved
        },
        blockId: setRes.data?.value || '',
        availableTasks,
        myTasks,
        withdrawals: wdRes.data || []
      });
    }

    if (action === 'answer_quiz') {
      const choice = Number(req.body.choice);
      if (choice === Number(user.quiz_data.answer)) {
        const next = { ...user.quiz_data, solved: true };
        await supabase.from('tg_users').update({ quiz_data: next }).eq('tg_id', user.tg_id);
        return res.json({ correct: true });
      }
      const freshQuiz = makeQuiz();
      await supabase.from('tg_users').update({ quiz_data: freshQuiz }).eq('tg_id', user.tg_id);
      return res.json({ correct: false, quiz: { q: freshQuiz.q, options: freshQuiz.options, solved: false } });
    }

    if (action === 'claim_gem') {
      if (!user.quiz_data?.solved) return res.status(400).json({ error: 'Solve the quiz first.' });
      const last = user.last_gem_at ? new Date(user.last_gem_at).getTime() : 0;
      if (Date.now() - last < 1500) return res.status(429).json({ error: 'Too fast! Wait a moment.' });

      const freshQuiz = makeQuiz();
      const newGems = user.gems + 1;
      await supabase.from('tg_users').update({
        gems: newGems,
        last_gem_at: new Date().toISOString(),
        quiz_data: freshQuiz
      }).eq('tg_id', user.tg_id);
      return res.json({ ok: true, gems: newGems });
    }

    if (action === 'unlock_task') {
      const taskId = req.body.taskId;
      const { data: task } = await supabase.from('tg_tasks').select('*').eq('id', taskId).eq('active', true).maybeSingle();
      if (!task) return res.status(404).json({ error: 'Task not available.' });
      if (user.gems < user.gems_target) return res.status(400).json({ error: `Need ${user.gems_target} gems to unlock.` });

      await supabase.from('tg_users').update({
        gems: user.gems - user.gems_target,
        gems_target: randTarget()
      }).eq('tg_id', user.tg_id);

      await supabase.from('tg_user_tasks').insert({
        tg_id: user.tg_id,
        task_id: task.id,
        status: 'unlocked'
      });
      return res.json({ ok: true });
    }

    if (action === 'start_step1') {
      const { data: ut } = await supabase.from('tg_user_tasks').select('*').eq('id', req.body.utId).eq('tg_id', user.tg_id).single();
      if (!ut) return res.status(404).json({ error: 'Task not found.' });
      if (ut.status === 'unlocked') {
        await supabase.from('tg_user_tasks').update({
          status: 'step1_running',
          step1_started_at: new Date().toISOString()
        }).eq('id', ut.id);
      }
      return res.json({ ok: true });
    }

    if (action === 'claim_step1') {
      const { data: ut } = await supabase.from('tg_user_tasks').select('*, tg_tasks(step1_coins)').eq('id', req.body.utId).eq('tg_id', user.tg_id).single();
      if (!ut || ut.status !== 'step1_running') return res.status(400).json({ error: 'Task not running.' });
      if (Date.now() - new Date(ut.step1_started_at).getTime() < STEP1_MS) {
        return res.status(400).json({ error: '2 minutes not completed yet.' });
      }
      const reward = ut.tg_tasks?.step1_coins || 50;
      await supabase.from('tg_users').update({ coins: user.coins + reward }).eq('tg_id', user.tg_id);
      await supabase.from('tg_user_tasks').update({ status: 'pending_ss1' }).eq('id', ut.id);
      return res.json({ ok: true, reward });
    }

    if (action === 'start_step2') {
      const { data: ut } = await supabase.from('tg_user_tasks').select('*').eq('id', req.body.utId).eq('tg_id', user.tg_id).single();
      if (!ut) return res.status(404).json({ error: 'Task not found.' });
      if (ut.status === 'cooldown_3h') {
        if (Date.now() - new Date(ut.step1_approved_at).getTime() < COOLDOWN_MS) {
          return res.status(400).json({ error: '3-hour cooldown not finished yet.' });
        }
        await supabase.from('tg_user_tasks').update({
          status: 'step2_running',
          step2_started_at: new Date().toISOString()
        }).eq('id', ut.id);
      }
      return res.json({ ok: true });
    }

    if (action === 'upload_proof') {
      const { utId, step, imageBase64 } = req.body;
      if (!imageBase64) return res.status(400).json({ error: 'Image missing.' });

      const { data: ut } = await supabase.from('tg_user_tasks').select('*, tg_tasks(title, step1_coins, step2_coins)').eq('id', utId).eq('tg_id', user.tg_id).single();
      if (!ut) return res.status(404).json({ error: 'Task not found.' });

      const cleanB64 = imageBase64.replace(/^data:image\/\w+;base64,/, '');
      const buffer = Buffer.from(cleanB64, 'base64');
      const filePath = `${user.tg_id}/${ut.id}_s${step}_${Date.now()}.jpg`;

      const { error: upErr } = await supabase.storage
        .from('tg-proofs')
        .upload(filePath, buffer, { contentType: 'image/jpeg', upsert: true });

      if (upErr) return res.status(500).json({ error: 'Storage upload failed: ' + upErr.message });

      const { data: pub } = supabase.storage.from('tg-proofs').getPublicUrl(filePath);
      const proofUrl = pub.publicUrl;
      const title = ut.tg_tasks?.title || 'Task';

      if (String(step) === '1' && ut.status === 'pending_ss1') {
        await supabase.from('tg_user_tasks').update({
          status: 'review_ss1',
          step1_proof_url: proofUrl
        }).eq('id', ut.id);

        await tgApi('sendPhoto', {
          chat_id: process.env.ADMIN_ID,
          photo: proofUrl,
          caption: `STEP 1 PROOF (+${ut.tg_tasks?.step1_coins || 50} Coins)\nUser: ${user.first_name} (@${user.username || 'none'})\nID: ${user.tg_id}\nTask: ${title}`,
          reply_markup: {
            inline_keyboard: [[
              { text: 'Approve', callback_data: `app1:${ut.id}` },
              { text: 'Reject', callback_data: `rej1:${ut.id}` }
            ]]
          }
        }).catch(() => {});

        return res.json({ ok: true });
      }

      if (String(step) === '2' && (ut.status === 'step2_running' || ut.status === 'step2_ready')) {
        if (ut.status === 'step2_running' && Date.now() - new Date(ut.step2_started_at).getTime() < STEP2_MS) {
          return res.status(400).json({ error: '5 minutes not completed yet.' });
        }
        await supabase.from('tg_user_tasks').update({
          status: 'review_ss2',
          step2_proof_url: proofUrl
        }).eq('id', ut.id);

        await tgApi('sendPhoto', {
          chat_id: process.env.ADMIN_ID,
          photo: proofUrl,
          caption: `STEP 2 BONUS PROOF (+${ut.tg_tasks?.step2_coins || 100} Coins)\nUser: ${user.first_name} (@${user.username || 'none'})\nID: ${user.tg_id}\nTask: ${title}`,
          reply_markup: {
            inline_keyboard: [[
              { text: 'Approve', callback_data: `app2:${ut.id}` },
              { text: 'Reject', callback_data: `rej2:${ut.id}` }
            ]]
          }
        }).catch(() => {});

        return res.json({ ok: true });
      }

      return res.status(400).json({ error: 'Proof upload not allowed right now.' });
    }

    if (action === 'withdraw') {
      const amountInr = Number(req.body.amount_inr);
      const method = String(req.body.method || '').trim();
      const details = String(req.body.account_details || '').trim();
      const reqCoins = REDEEM_TIERS[amountInr];

      if (!reqCoins) return res.status(400).json({ error: 'Invalid redeem amount.' });
      if (!method || details.length < 4) return res.status(400).json({ error: 'Enter valid UPI ID or email.' });
      if (user.coins < reqCoins) return res.status(400).json({ error: `Need ${reqCoins} coins.` });

      await supabase.from('tg_users').update({ coins: user.coins - reqCoins }).eq('tg_id', user.tg_id);
      const { data: wd } = await supabase.from('tg_withdrawals').insert({
        tg_id: user.tg_id,
        method,
        account_details: details,
        coins: reqCoins,
        amount_inr: amountInr,
        status: 'pending'
      }).select('*').single();

      await tgApi('sendMessage', {
        chat_id: process.env.ADMIN_ID,
        text: `NEW WITHDRAWAL\nUser: ${user.first_name} (${user.tg_id})\nAmount: Rs.${amountInr} (${reqCoins} Coins)\nMethod: ${method}\nDetails: ${details}`,
        reply_markup: {
          inline_keyboard: [[
            { text: 'Mark Paid', callback_data: `wdpay:${wd.id}` },
            { text: 'Reject & Refund', callback_data: `wdrej:${wd.id}` }
          ]]
        }
      }).catch(() => {});

      return res.json({ ok: true });
    }

    // --- ADMIN ROUTES ---
    if (!isAdmin) return res.status(403).json({ error: 'Admin only.' });

    if (action === 'admin_data') {
      const [uRes, tRes, pRes, wRes, sRes] = await Promise.all([
        supabase.from('tg_users').select('tg_id, coins'),
        supabase.from('tg_tasks').select('*').order('created_at', { ascending: false }),
        supabase.from('tg_user_tasks').select('*, tg_tasks(title, step1_coins, step2_coins), tg_users(first_name, username)').in('status', ['review_ss1', 'review_ss2']).order('created_at', { ascending: true }),
        supabase.from('tg_withdrawals').select('*, tg_users(first_name, username)').eq('status', 'pending').order('created_at', { ascending: true }),
        supabase.from('tg_settings').select('value').eq('key', 'adsgram_block_id').maybeSingle()
      ]);

      const users = uRes.data || [];
      return res.json({
        stats: {
          users: users.length,
          totalCoins: users.reduce((s, x) => s + (x.coins || 0), 0),
          pendingProofs: (pRes.data || []).length,
          pendingWithdrawals: (wRes.data || []).length
        },
        tasks: tRes.data || [],
        proofs: pRes.data || [],
        withdrawals: wRes.data || [],
        blockId: sRes.data?.value || ''
      });
    }

    if (action === 'admin_add_task') {
      const { title, link, rules, step1_coins, step2_coins } = req.body;
      if (!title || !link || !rules) return res.status(400).json({ error: 'Fill title, link and rules.' });
      await supabase.from('tg_tasks').insert({
        title: title.trim(),
        link: link.trim(),
        rules: rules.trim(),
        step1_coins: Number(step1_coins) || 50,
        step2_coins: Number(step2_coins) || 100,
        active: true
      });
      return res.json({ ok: true });
    }

    if (action === 'admin_toggle_task') {
      await supabase.from('tg_tasks').update({ active: !!req.body.active }).eq('id', req.body.taskId);
      return res.json({ ok: true });
    }

    if (action === 'admin_review_proof') {
      const result = await reviewTaskProof(req.body.utId, Number(req.body.step), !!req.body.approve);
      return res.json(result);
    }

    if (action === 'admin_review_wd') {
      const result = await reviewWithdrawal(req.body.wdId, !!req.body.approve);
      return res.json(result);
    }

    if (action === 'admin_save_block') {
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
