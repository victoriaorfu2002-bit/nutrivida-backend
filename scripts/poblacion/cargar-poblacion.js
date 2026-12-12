const fs = require('fs');
const crypto = require('crypto');

const aplicar = process.env.APLICAR === 'SI';
const m = JSON.parse(fs.readFileSync(process.env.MAESTRO || `${__dirname}/maestro.json`, 'utf8'));
const exigir = (condicion, mensaje) => { if (!condicion) throw new Error(mensaje); };

const huella = (texto) => crypto.createHash('sha256').update(`nutrivida-carga|${texto}`).digest('hex');
const oid = (logico) => ObjectId(huella(logico).slice(0, 24));
const uuid = (logico) => huella(logico).replace(/^(.{8})(.{4})(.{4})(.{4})(.{12}).*$/, '$1-$2-$3-$4-$5');
const entero = (valor) => NumberInt(valor);
const largo = (valor) => NumberLong(String(valor));
const decimal = (valor) => Double(valor);
const MINUTO = 60000;
const DIA = 24 * 60 * MINUTO;
const SEMANA = 7 * DIA;
const paquete = (servicio, modelo) => `cl.nutrivida.${servicio}.modelo.${modelo}`;

const ahora = process.env.FECHA_CARGA ? new Date(process.env.FECHA_CARGA) : new Date();
exigir(!Number.isNaN(ahora.getTime()), 'FECHA_CARGA no es una fecha válida');
const referencia = new Date(m.fechaReferencia);
const pivote = m.citas.filter((c) => c.estado === 'REALIZADA').sort((a, b) => a.inicio.localeCompare(b.inicio))[0];
const horaLocal = new Intl.DateTimeFormat('en-CA', { timeZone: m.zonaHoraria, hourCycle: 'h23', year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', second: '2-digit' });
const comoLocal = (instante) => {
  const p = Object.fromEntries(horaLocal.formatToParts(new Date(instante)).map((x) => [x.type, x.value]));
  return Date.UTC(Number(p.year), Number(p.month) - 1, Number(p.day), Number(p.hour), Number(p.minute), Number(p.second));
};
const desplazarDias = (valor, dias) => {
  const original = Math.floor(new Date(valor).getTime() / 1000) * 1000;
  const local = comoLocal(original) + dias * DIA;
  let instante = local;
  for (let i = 0; i < 2; i += 1) instante += local - comoLocal(instante);
  return new Date(instante);
};

const colecciones = db.getCollectionNames();
for (const nombre of ['usuarios', 'pacientes', 'nutricionistas', 'servicios', 'agendas', 'citas', 'ocupaciones_agenda', 'pagos', 'fichas_clinicas', 'mediciones', 'planes_alimentarios', 'solicitudes_contacto']) {
  exigir(colecciones.includes(nombre), `Falta la colección ${nombre}: inicie una vez los tres servicios contra esta base antes de cargar`);
}

const yaCargada = db.citas.findOne({ _id: oid(pivote.id) });
const semanas = yaCargada
  ? Math.round((yaCargada.inicio - new Date(pivote.inicio)) / SEMANA)
  : Math.max(0, Math.ceil((ahora - referencia) / SEMANA));
const programada = (valor) => desplazarDias(valor, semanas * 7);
const historica = (valor) => {
  const original = new Date(valor);
  if (original <= new Date(referencia.getTime() - SEMANA)) return programada(valor);
  return new Date(Math.min(programada(valor).getTime(), original.getTime() + Math.max(0, ahora - referencia)));
};
const hoy = new Date(comoLocal(ahora)).toISOString().slice(0, 10);
const diaDesplazado = (texto) => new Date(Date.parse(`${texto}T12:00:00Z`) + semanas * SEMANA).toISOString().slice(0, 10);
const diaHistorico = (texto) => [diaDesplazado(texto), hoy].sort()[0];

const correoAdministrador = (process.env.NUTRIVIDA_ADMIN_CORREO || m.usuarios.find((u) => u.rol === 'ADMINISTRADOR').correo).toLowerCase();
const administrador = db.usuarios.findOne({ correo: correoAdministrador });
exigir(administrador && administrador.rol === 'ADMINISTRADOR', `No existe el administrador ${correoAdministrador}: configure NUTRIVIDA_ADMIN_CORREO e inicie el servicio de autenticación`);
const hashPropio = process.env.NUTRIVIDA_HASH_CUENTAS;
exigir(!hashPropio || /^\$2[aby]\$\d\d\$[./0-9A-Za-z]{53}$/.test(hashPropio), 'NUTRIVIDA_HASH_CUENTAS no es un hash BCrypt');
const hashCuentas = hashPropio || administrador.hashContrasena;

const idUsuario = new Map(m.usuarios.map((u) => [u.id, u.rol === 'ADMINISTRADOR' ? administrador._id : oid(u.id)]));
const paciente = new Map(m.pacientes.map((p) => [p.id, p]));
const nutricionista = new Map(m.nutricionistas.map((n) => [n.id, n]));
const prestacion = new Map(m.prestaciones.map((s) => [s.id, s]));
const citaPorId = new Map(m.citas.map((c) => [c.id, c]));
const reprogramacion = new Map(m.reprogramaciones.map((r) => [r.citaId, r]));
const usuarioDeNutricionista = (id) => idUsuario.get(nutricionista.get(id).usuarioId);

const documentos = {};
documentos.usuarios = m.usuarios.filter((u) => u.rol !== 'ADMINISTRADOR').map((u) => ({
  _id: idUsuario.get(u.id), correo: u.correo, hashContrasena: hashCuentas, nombreCompleto: u.nombre, rol: u.rol, activo: u.activo,
  creadoEn: ahora, actualizadoEn: ahora, version: largo(0), _class: paquete('autenticacion', 'Usuario'),
}));

documentos.servicios = m.prestaciones.map((s) => ({
  _id: oid(s.id), nombre: s.nombre, descripcion: s.descripcion, categoria: s.categoria, duracionMinutos: entero(s.duracionMinutos), precioReferencial: entero(s.precio), activo: s.activo,
  objetivos: s.objetivos, publicoObjetivo: s.publicoObjetivo, beneficios: s.beneficios, incluye: s.incluye, creadoEn: ahora, actualizadoEn: ahora, version: largo(0), _class: paquete('clinico', 'ServicioNutricional'),
}));

documentos.nutricionistas = m.nutricionistas.map((n) => ({
  _id: oid(n.id), usuarioId: idUsuario.get(n.usuarioId), nombreCompleto: n.nombre, titulo: n.titulo, especialidades: n.especialidades, biografia: n.biografia, experiencia: n.experiencia,
  ...(n.fotoUrl ? { fotoUrl: n.fotoUrl } : {}), serviciosIds: n.prestacionesIds.map(oid), activo: true, creadoEn: ahora, actualizadoEn: ahora, version: largo(0), _class: paquete('clinico', 'Nutricionista'),
}));

documentos.agendas = m.agendas.map((a) => ({
  _id: oid(a.nutricionistaId), horariosSemanales: a.horariosSemanales,
  bloqueos: m.bloqueos.filter((b) => b.nutricionistaId === a.nutricionistaId).map((b) => ({ identificador: uuid(b.id), inicio: programada(b.inicio), fin: programada(b.fin), motivo: b.motivo, tipo: b.tipo })),
  activa: true, actualizadaEn: ahora, version: largo(0), _class: paquete('agenda', 'Agenda'),
}));

documentos.pacientes = m.pacientes.map((p) => ({
  _id: oid(p.id), usuarioId: idUsuario.get(p.usuarioId), nombreCompleto: p.nombre, correo: p.correo,
  ...Object.fromEntries(['rut', 'telefono', 'fechaNacimiento', 'sexo'].filter((c) => p[c]).map((c) => [c, p[c]])),
  activo: p.activo, nutricionistasAutorizados: m.asignaciones.filter((a) => a.pacienteId === p.id).map((a) => oid(a.nutricionistaId)),
  creadoEn: ahora, actualizadoEn: ahora, version: largo(0), _class: paquete('clinico', 'Paciente'),
}));

documentos.citas = [];
documentos.ocupaciones_agenda = [];
for (const c of m.citas) {
  const s = prestacion.get(c.prestacionId);
  const inicio = programada(c.inicio);
  const fin = programada(c.fin);
  const respaldo = (indice) => new Date(Math.min(inicio.getTime() - 7 * DIA, ahora.getTime() - DIA) + indice * MINUTO);
  const historial = c.historial.map((h, indice) => ({
    evento: h.evento, estado: h.estado, fecha: h.fecha ? historica(h.fecha) : respaldo(indice),
    usuarioId: ['SOLICITUD', 'CANCELACION'].includes(h.evento) ? idUsuario.get(paciente.get(c.pacienteId).usuarioId) : usuarioDeNutricionista(c.nutricionistaId),
    ...(h.evento === 'REPROGRAMACION' && reprogramacion.has(c.id)
      ? { detalle: `${reprogramacion.get(c.id).motivo} (anterior: ${programada(reprogramacion.get(c.id).inicioAnterior).toISOString()})` } : {}),
  }));
  documentos.citas.push({
    _id: oid(c.id), pacienteId: oid(c.pacienteId), nombrePaciente: paciente.get(c.pacienteId).nombre, nutricionistaId: oid(c.nutricionistaId), nombreNutricionista: nutricionista.get(c.nutricionistaId).nombre,
    servicioId: oid(c.prestacionId), nombreServicio: s.nombre, duracionMinutos: entero(c.duracionMinutos), precioReferencial: entero(c.precio), inicio, fin, motivoConsulta: c.motivo,
    estado: c.estado, pagada: c.pagada, historialEstados: historial, creadaEn: historial[0].fecha, actualizadaEn: historial[historial.length - 1].fecha, version: largo(0), _class: paquete('agenda', 'Cita'),
  });
  if (!['CANCELADA', 'RECHAZADA'].includes(c.estado) && !db.citas.findOne({ _id: oid(c.id) })) {
    for (let t = inicio.getTime(); t < fin.getTime(); t += 15 * MINUTO) {
      documentos.ocupaciones_agenda.push({ _id: `${oid(c.nutricionistaId).toString()}|${t}`, nutricionistaId: oid(c.nutricionistaId), bloqueInicio: new Date(t), citaId: oid(c.id), _class: paquete('agenda', 'OcupacionAgenda') });
    }
  }
}

documentos.pagos = m.pagos.map((g) => {
  const emitido = g.fecha ? historica(g.fecha) : new Date(Math.min(programada(citaPorId.get(g.citaId).inicio).getTime() - 4 * DIA, ahora.getTime()));
  const numero = g.comprobante || `NV-${emitido.toISOString().slice(0, 10).replace(/-/g, '')}-${huella(g.id).slice(0, 6).toUpperCase()}`;
  return {
    _id: oid(g.id), citaId: oid(g.citaId), pacienteId: oid(g.pacienteId), monto: entero(g.monto), estado: g.estado, metodo: g.metodo,
    ...(g.estado === 'RECHAZADO_SIMULADO' ? {} : { comprobante: { numero, emitidoEn: emitido, glosa: 'COMPROBANTE FICTICIO - PAGO SIMULADO SIN VALOR TRIBUTARIO' } }),
    creadoEn: emitido, version: largo(0), _class: paquete('agenda', 'Pago'),
  };
});

const idEvolucion = new Map(m.evoluciones.map((e) => [e.id, uuid(e.id)]));
const evolucionPorId = new Map(m.evoluciones.map((e) => [e.id, e]));
documentos.fichas_clinicas = m.fichas.map((f) => {
  const evoluciones = m.evoluciones.filter((e) => e.fichaId === f.id).map((e) => ({
    identificador: idEvolucion.get(e.id),
    fecha: e.fecha ? historica(e.fecha) : new Date(Math.min(historica(evolucionPorId.get(e.corrigeEvolucionId).fecha).getTime() + DIA, ahora.getTime())),
    nutricionistaId: oid(e.nutricionistaId), citaId: oid(e.citaId), descripcion: e.descripcion, indicaciones: e.indicaciones, corregida: e.corregida,
    ...(e.corrigeEvolucionId ? { corrigeEvolucionId: idEvolucion.get(e.corrigeEvolucionId), motivoCorreccion: e.motivoCorreccion } : {}),
  }));
  const correcciones = m.correccionesFicha.filter((c) => c.fichaId === f.id).map((c) => ({
    fecha: ahora, usuarioId: usuarioDeNutricionista(f.nutricionistaId).toString(), motivo: c.motivo,
    valorAnterior: JSON.stringify({ indicaciones: 'Continuar con el plan y registrar avances.' }),
  }));
  return {
    _id: oid(f.id), pacienteId: oid(f.pacienteId), nutricionistaResponsableId: oid(f.nutricionistaId), fechaApertura: historica(f.fechaApertura), motivoConsulta: f.motivoConsulta,
    antecedentes: f.antecedentes, alergias: f.alergias, intolerancias: f.intolerancias, habitosAlimentarios: f.habitosAlimentarios,
    actividadFisica: { ...f.actividadFisica, sesionesPorSemana: entero(f.actividadFisica.sesionesPorSemana) }, objetivosNutricionales: f.objetivosNutricionales, evaluacion: f.evaluacion,
    diagnosticoNutricional: f.diagnosticoNutricional, planIntervencion: f.planIntervencion, indicaciones: f.indicaciones, estado: f.estado, evoluciones, correcciones,
    actualizadoEn: ahora, version: largo(0), _class: paquete('clinico', 'FichaClinica'),
  };
});

documentos.mediciones = m.mediciones.map((x) => ({
  _id: oid(x.id), pacienteId: oid(x.pacienteId), nutricionistaId: oid(x.nutricionistaId), fecha: historica(x.fecha), pesoKg: decimal(x.pesoKg), estaturaCm: decimal(x.estaturaCm), imc: decimal(x.imc),
  ...(x.cinturaCm != null ? { cinturaCm: decimal(x.cinturaCm) } : {}), observaciones: x.observaciones, estado: x.estado,
  ...(x.motivoAnulacion ? { motivoAnulacion: x.motivoAnulacion } : {}), creadoEn: historica(x.fecha), version: largo(0), _class: paquete('clinico', 'Medicion'),
}));

documentos.planes_alimentarios = m.planes.map((p) => ({
  _id: oid(p.id), pacienteId: oid(p.pacienteId), nutricionistaId: oid(p.nutricionistaId), numeroVersion: entero(p.numeroVersion), estado: p.estado, vigenteDesde: diaHistorico(p.vigenteDesde),
  ...(p.vigenteHasta ? { vigenteHasta: diaDesplazado(p.vigenteHasta) } : {}), objetivos: p.objetivos,
  comidas: p.comidas.map((c) => ({ nombre: c.nombre, horario: c.horario, alimentos: c.alimentos.map((a) => ({ alimento: a.alimento, cantidad: decimal(a.cantidad), unidad: a.unidad })) })),
  recomendacionesGenerales: p.recomendacionesGenerales, ...(p.planAnteriorId ? { planAnteriorId: oid(p.planAnteriorId) } : {}),
  creadoEn: new Date(`${diaHistorico(p.vigenteDesde)}T12:00:00Z`), version: largo(0), _class: paquete('clinico', 'PlanAlimentario'),
}));

documentos.solicitudes_contacto = m.solicitudesContacto.map((s) => ({
  _id: oid(s.id), nombre: s.nombre, correo: s.correo, telefono: s.telefono, mensaje: s.mensaje, estado: s.estado, claveDuplicado: huella(`contacto|${s.correo}|${s.mensaje}`),
  creadoEn: ahora, actualizadoEn: ahora, _class: paquete('clinico', 'SolicitudContacto'),
}));

const ajenos = Object.fromEntries(['usuarios', 'pacientes', 'citas', 'servicios', 'nutricionistas'].map((coleccion) => {
  const propios = documentos[coleccion].map((d) => d._id).concat(coleccion === 'usuarios' ? [administrador._id] : []);
  return [coleccion, db.getCollection(coleccion).countDocuments({ _id: { $nin: propios } })];
}));
if (!yaCargada) {
  exigir(Object.values(ajenos).every((n) => n === 0), `La base contiene datos que no son de esta carga: ${JSON.stringify(ajenos)}`);
}

const resumen = {};
for (const [coleccion, lista] of Object.entries(documentos)) {
  const validador = db.getCollectionInfos({ name: coleccion })[0].options.validator || {};
  const validos = lista.length ? db.aggregate([{ $documents: lista.map((d) => ({ $literal: d })) }, { $match: validador }]).toArray().length : 0;
  const existentes = db.getCollection(coleccion).countDocuments({ _id: { $in: lista.map((d) => d._id) } });
  resumen[coleccion] = { total: lista.length, validos, porInsertar: lista.length - existentes };
}
const invalidas = Object.entries(resumen).filter(([, r]) => r.total !== r.validos).map(([c]) => c);
const servidor = db.getMongo().getURI().replace(/\/\/[^/]*@/, '//').split('?')[0];
print(JSON.stringify({ destino: { servidor, base: db.getName() }, modo: aplicar ? 'APLICAR' : 'SIMULACION (sin escrituras)', semanasDesplazadas: semanas, resumen, invalidas }));

if (aplicar) {
  exigir(process.env.CONFIRMAR_BASE === db.getName(), `Para aplicar, indique CONFIRMAR_BASE=${db.getName()}`);
  exigir(!invalidas.length, 'Hay documentos que no cumplen el esquema; no se escribe nada');
  for (const [coleccion, lista] of Object.entries(documentos)) {
    if (lista.length) {
      db.getCollection(coleccion).bulkWrite(lista.map(({ _id, ...resto }) => ({ updateOne: { filter: { _id }, update: { $setOnInsert: resto }, upsert: true } })), { ordered: true });
    }
  }
  print('Carga terminada');
}
