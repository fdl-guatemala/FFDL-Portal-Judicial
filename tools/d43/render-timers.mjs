import { execFileSync } from 'node:child_process';
import { writeFile } from 'node:fs/promises';
import { join } from 'node:path';

const output = process.argv[2];
if (!output) throw new Error('Indica un directorio vacío de salida');
const schedules = [
  ['webjudicial-backup', process.env.D43_BACKUP_CALENDAR],
  ['webjudicial-backup-check', process.env.D43_CHECK_CALENDAR],
];
for (const [, schedule] of schedules) {
  if (!schedule?.trim() || schedule.length > 160 || /[\r\n\0]/.test(schedule)) {
    throw new Error('Horario systemd ausente o inválido');
  }
  execFileSync('systemd-analyze', ['calendar', '--', schedule], { stdio: 'ignore' });
}
for (const [service, schedule] of schedules) {
  await writeFile(join(output, service + '.timer'), `[Unit]
Description=Schedule ${service}

[Timer]
OnCalendar=${schedule}
Persistent=false
Unit=${service}.service

[Install]
WantedBy=timers.target
`, { flag: 'wx' });
}
