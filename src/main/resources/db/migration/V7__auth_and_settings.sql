-- Login for the local instance and per-account preferences.

create table users
(
    id            uuid primary key,
    username      text        not null unique,
    password_hash text        not null,
    created_at    timestamptz not null default now()
);

create table user_settings
(
    user_id            uuid primary key references users (id) on delete cascade,
    theme              text        not null default 'SYSTEM' check (theme in ('SYSTEM', 'LIGHT', 'DARK')),
    default_model      text,
    system_prompt      text,
    documents_enabled  boolean     not null default true,
    web_search_enabled boolean     not null default false,
    tools_enabled      boolean     not null default true,
    updated_at         timestamptz not null default now()
);
