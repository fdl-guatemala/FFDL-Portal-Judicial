create table sucursales (
    id int generated always as identity primary key,
    codigo varchar(10) not null unique,
    nombre varchar(100) not null
);

create table roles (
    id int generated always as identity primary key,
    nombre varchar(50) not null unique
);

create table estados (
    id int generated always as identity primary key,
    nombre varchar(60) not null unique,
    es_final boolean not null default false
);

create table tipos_juicio (
    id int generated always as identity primary key,
    nombre varchar(80) not null unique
);

create table tipos_garantia (
    id int generated always as identity primary key,
    nombre varchar(80) not null unique
);

create table oficiales (
    id int generated always as identity primary key,
    nombre varchar(100) not null unique
);

create table grupos (
    id int generated always as identity primary key,
    version bigint not null default 0 check (version >= 0),
    codigo varchar(30) not null unique,
    nombre varchar(150)
);

insert into roles (nombre) values
    ('Admin'),
    ('Asistente'),
    ('Asesor legal'),
    ('Gerente de sucursal'),
    ('Gerencia general'),
    ('Auditoria'),
    ('Jefe de operaciones');

create table usuarios (
    version bigint not null default 0 check (version >= 0),
    id int generated always as identity primary key,
    nombre varchar(100) not null,
    correo varchar(150) not null unique,
    contrasena_hash varchar(255) not null,
    rol_id int not null,
    sucursal_id int,
    activo boolean not null default true,
    creado_en timestamp not null default now(),

    foreign key (rol_id)
        references roles(id),
    foreign key (sucursal_id)
        references sucursales(id)
);

create table casos (
    id int generated always as identity primary key,
    version bigint not null default 0 check (version >= 0),
    sucursal_id int not null,
    correlativo int not null,
    grupo_id int,
    no_asistencia_financiera varchar(50),
    tipo_garantia_id int,
    fecha_traslado_juridico date not null,
    juzgado varchar(150),
    no_expediente varchar(50),
    oficial_id int,
    tipo_juicio_id int,
    estado_id int,
    fecha_presentacion_demanda date,
    demanda_presentada boolean not null default false,
    con_lugar boolean not null default false,
    oficios_entregados_juzgado boolean not null default false,
    oficios_bancos_presentados boolean not null default false,
    oficio_salario_presentado boolean not null default false,
    cancelado boolean not null default false,
    desistido boolean not null default false,
    archivado boolean not null default false,
    actualizado_en timestamp not null default now(),

    foreign key (sucursal_id)
        references sucursales(id),
    foreign key (grupo_id)
        references grupos(id),
    foreign key (tipo_garantia_id)
        references tipos_garantia(id),
    foreign key (oficial_id)
        references oficiales(id),
    foreign key (tipo_juicio_id)
        references tipos_juicio(id),
    foreign key (estado_id)
        references estados(id),

    constraint uq_caso_sucursal_correlativo
        unique (sucursal_id, correlativo),
    constraint uq_casos_grupo
        unique (grupo_id)
);

create table demandados (
    id int generated always as identity primary key,
    version bigint not null default 0 check (version >= 0),
    caso_id int not null,
    nombre varchar(150) not null,
    monto_demanda numeric(12,2) check (monto_demanda >= 0),
    capital numeric(12,2) not null default 0 check (capital >= 0),
    gastos_administrativos numeric(12,2) not null default 0 check (gastos_administrativos >= 0),
    mora numeric(12,2) not null default 0 check (mora >= 0),
    saldo_sistema numeric(12,2),
    gastos_cobranza numeric(12,2) not null default 0 check (gastos_cobranza >= 0),
    costas_procesales numeric(12,2) not null default 0 check (costas_procesales >= 0),
    edictos numeric(12,2) not null default 0 check (edictos >= 0),
    origen_datos varchar(30),
    referencia_origen varchar(150),

    foreign key (caso_id)
        references casos(id)
);

create table actuaciones (
    version bigint not null default 0 check (version >= 0),
    id int generated always as identity primary key,
    caso_id int not null,
    demandado_id int,
    fecha date not null,
    descripcion text not null,
    usuario_id int not null,

    foreign key (caso_id)
        references casos(id),
    foreign key (demandado_id)
        references demandados(id),
    foreign key (usuario_id)
        references usuarios(id)
);

create table categorias_documento (
    id int generated always as identity primary key,
    nombre varchar(100) not null unique,
    constraint ck_categorias_documento_nombre check (btrim(nombre) <> '')
);

insert into categorias_documento(nombre) values
    ('Cheque'), ('Pagaré'), ('Documento judicial'), ('Identificación'), ('Otro');

create table documentos (
    version bigint not null default 0 check (version >= 0),
    id int generated always as identity primary key,
    caso_id int not null,
    demandado_id int,
    nombre varchar(255) not null,
    ruta varchar(500) not null,
    tipo varchar(100) not null,
    categoria_id int not null,
    tamano_bytes int not null check (tamano_bytes > 0),
    subido_por int not null,
    subido_en timestamp not null default now(),

    foreign key (caso_id)
        references casos(id),
    foreign key (demandado_id)
        references demandados(id),
    foreign key (categoria_id)
        references categorias_documento(id),
    foreign key (subido_por)
        references usuarios(id)
);

create table auditoria (
    id bigint generated always as identity primary key,
    usuario_id int not null,
    accion varchar(20) not null,
    tabla varchar(50) not null,
    registro_id int not null,
    valor_anterior jsonb,
    valor_nuevo jsonb,
    fecha timestamp not null default now(),

    foreign key (usuario_id)
        references usuarios(id)
);

-- index

create index idx_casos_estado on casos (estado_id);
create index idx_casos_traslado on casos (fecha_traslado_juridico);
create index idx_casos_grupo on casos (grupo_id);
create index idx_demandados_caso on demandados (caso_id);
create index idx_demandados_nombre on demandados (lower(nombre));
create index idx_actuaciones_caso on actuaciones (caso_id, fecha desc);
create index idx_documentos_caso on documentos (caso_id);
create index idx_auditoria_registro on auditoria (tabla, registro_id);

create index idx_actuaciones_demandado on actuaciones (demandado_id);
create index idx_documentos_demandado on documentos (demandado_id);
