// Regenerates the backend handoff collection from the agreed request shapes.
const fs = require('node:fs');
const path = require('node:path');
const root = path.resolve(__dirname, '..');
const requests = [];
function add(name, method, endpoint, body, producer = false) {
  const request = {method, header:[{key:'Accept',value:'application/json'}],
    auth:{type:'bearer',bearer:[{key:'token',value:producer?'{{ingestKey}}':'{{devToken}}',type:'string'}]},
    url:'{{baseUrl}}'+endpoint};
  if(body) {request.header.push({key:'Content-Type',value:'application/json; charset=utf-8'});request.body={mode:'raw',raw:JSON.stringify(body,null,2),options:{raw:{language:'json'}}};}
  requests.push({name,request});
}
add('01 Health','GET','/api/health');
add('02 Projects (optional module)','GET','/api/projects?limit=100');
add('03 Incidents first page','GET','/api/incidents?limit=100');
add('04 Incidents next page','GET','/api/incidents?limit=100&cursor={{cursor}}');
add('05 Incident detail','GET','/api/incidents/{{incidentId}}');
add('06 Receive incident / assign team','POST','/api/incidents/{{incidentId}}/status',{status:'Đang xử lý',owner:'Dev HRM'});
add('07 Complete incident','POST','/api/incidents/{{incidentId}}/status',{status:'Đã xử lý',owner:'Dev HRM'});
add('08 Add note (reuse noteId on retry)','POST','/api/incidents/{{incidentId}}/notes',{noteId:'{{noteId}}',actor:'Dev minh họa',text:'Đã đối chiếu source và kiểm tra dữ liệu đầu vào.'});
add('09 Notification inbox (optional module)','GET','/api/notifications?limit=100');
add('10 Mark notification read','POST','/api/notifications/{{notificationId}}/read',{read:true});
add('11 Register FCM device (optional module)','POST','/api/devices',{installationId:'{{installationId}}',token:'{{fcmToken}}',platform:'android',provider:'fcm'});
add('12 Unregister device','DELETE','/api/devices/{{installationId}}');
const ingest=JSON.parse(fs.readFileSync(path.join(root,'api/examples/ingest.json'),'utf8'));
ingest.eventId='{{eventId}}'; ingest.occurredAt='{{$isoTimestamp}}';
add('13 Producer ingest exception','POST','/api/events',ingest,true);
add('14 Producer event job','GET','/api/events/{{eventId}}',null,true);
add('15 Controlled demo exception (optional)','POST','/api/demo/events',{eventId:'{{eventId}}',kind:'null',project:'HRM'});
const collection={info:{name:'LogLensApp API contract 1.0',description:'Backend handoff. Replace variables locally. Never commit real credentials. Optional modules need implementation in the new server.',schema:'https://schema.getpostman.com/json/collection/v2.1.0/collection.json'},
  variable:Object.entries({baseUrl:'http://localhost:8787',devToken:'demo-dev-key',ingestKey:'demo-ingest-key',incidentId:'INC-HRM-001',notificationId:'NOTI-HRM-001',installationId:'REPLACE_INSTALLATION_ID',fcmToken:'REPLACE_DEVICE_TOKEN',noteId:'note-example-001',eventId:'event-example-001',cursor:''}).map(([key,value])=>({key,value,type:'string'})),item:requests};
fs.writeFileSync(path.join(root,'api/LogLensApp.postman_collection.json'),JSON.stringify(collection,null,2)+'\n');
process.stdout.write(`Exported ${requests.length} requests.\n`);
