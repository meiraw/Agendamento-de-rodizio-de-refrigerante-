// O JAR já inclui o frontend. Para desenvolvimento com Vite, use o backend na porta 8081.
const { spawn } = require('node:child_process');
const fs = require('node:fs');
const path = require('node:path');
process.chdir(__dirname);
if (fs.existsSync('.env')) process.loadEnvFile('.env');
const jar = 'target/lacoquinha-0.0.1-SNAPSHOT.jar';
if (!fs.existsSync(jar) || !fs.existsSync('application-local.properties')) {
  throw new Error('Verifique application-local.properties e gere o JAR com o Maven.');
}
const java = process.env.JAVA_HOME ? path.join(process.env.JAVA_HOME,'bin','java') : 'java';
const server = spawn(java,['-jar',jar,'--spring.profiles.active=local','--server.port=5173'],{
  env:{...process.env,DB_PASSWORD:process.env.DB_PASSWORD || process.env.POSTGRES_PASSWORD},
  stdio:'inherit', windowsHide:true
});
server.on('exit',code=>{process.exitCode=code ?? 1;});
