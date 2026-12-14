// JanitorBot — bot-mãos do bench. Comandos via arquivo:
//   echo "goto 4109 22" > ~/bot/commands.txt   (consome tudo, uma linha por comando)
//   Comandos: goto <x> <z> | chat <msg> | attack <segundos> | stop | status
const mineflayer = require('mineflayer')
const { pathfinder, Movements, goals } = require('mineflayer-pathfinder')
const fs = require('fs')

const bot = mineflayer.createBot({
  host: '127.0.0.1',
  port: 25565,
  username: 'JanitorBot',
  version: '1.21.1',
})

bot.loadPlugin(pathfinder)

let queue = []
let busy = false

function log(msg) {
  fs.appendFileSync('/home/codespace/bot/status.log', new Date().toISOString() + ' ' + msg + '\n')
}

bot.once('spawn', () => {
  log('spawned at ' + bot.entity.position)
  bot.chat('The Janitor esta de plantao!')
})

bot.on('chat', (username, message) => {
  if (username === bot.username) return
  log('chat de ' + username + ': ' + message)
})

function attackNearest(seconds) {
  const end = Date.now() + (seconds || 10) * 1000
  const timer = setInterval(() => {
    if (Date.now() > end) { clearInterval(timer); busy = false; return }
    const target = bot.nearestEntity(e => e.type === 'hostile' || e.type === 'player')
    if (!target) return
    bot.lookAt(target.position.offset(0, target.height, 0)).then(() => bot.attack(target))
  }, 900)
}

function walkTo(x, z) {
  const mcData = require('minecraft-data')(bot.version)
  const movements = new Movements(bot)
  bot.pathfinder.setMovements(movements)
  bot.pathfinder.setGoal(new goals.GoalNear(x, bot.entity.position.y, z, 2))
  bot.once('goal_reached', () => { log('chegou em ' + x + ',' + z); busy = false })
}

function runQueue() {
  if (busy || queue.length === 0) return
  busy = true
  const line = queue.shift()
  const [cmd, ...args] = line.split(' ')
  log('executando: ' + line)
  if (cmd === 'goto') { walkTo(Number(args[0]), Number(args[1])) }
  else if (cmd === 'attack') { attackNearest(Number(args[0]) || 10) }
  else if (cmd === 'chat') { bot.chat(args.join(' ')); busy = false }
  else if (cmd === 'stop') { bot.pathfinder.stop(); busy = false }
  else { busy = false }
  setTimeout(runQueue, 500)
}

setInterval(() => {
  try {
    const data = fs.readFileSync('/home/codespace/bot/commands.txt', 'utf8').trim()
    if (!data) return
    fs.writeFileSync('/home/codespace/bot/commands.txt', '')
    queue = data.split('\n').map(s => s.trim()).filter(Boolean)
    runQueue()
  } catch (e) { /* arquivo ausente: ok */ }
}, 2000)

bot.on('kicked', r => log('kicked: ' + JSON.stringify(r)))
bot.on('error', e => log('error: ' + e.message))
