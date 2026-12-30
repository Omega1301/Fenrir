-- FENRIR Manager - Optional Free-Tier Supabase PostgreSQL Schema
-- Run this in Supabase SQL Editor if you want a dynamic cloud database & storage backend.
-- Never place service_role keys inside the Android APK.

create table if not exists categories (
    id text primary key,
    name text not null unique,
    rune text not null default 'ᚲ',
    created_at timestamptz default now()
);

create table if not exists apps (
    id uuid primary key default gen_random_uuid(),
    package_name text not null unique,
    name text not null,
    developer text not null default 'Omega1301',
    category text not null default 'Utilities',
    short_description text not null default '',
    description text not null default '',
    icon_url text not null default '',
    screenshot_urls text[] not null default '{}',
    featured boolean not null default false,
    published boolean not null default true,
    tags text[] not null default '{}',
    added_at timestamptz default now(),
    updated_at timestamptz default now()
);

create table if not exists releases (
    id uuid primary key default gen_random_uuid(),
    app_id uuid not null references apps(id) on delete cascade,
    version_name text not null,
    version_code bigint not null,
    apk_url text not null,
    sha256 text not null check (char_length(sha256) = 64),
    size_bytes bigint not null default 0,
    min_android_sdk int not null default 23,
    changelog text not null default '',
    released_at timestamptz default now(),
    unique (app_id, version_code)
);

create table if not exists announcements (
    id uuid primary key default gen_random_uuid(),
    title text not null,
    message text not null,
    package_name text not null default '',
    type text not null default 'ANNOUNCEMENT',
    created_at timestamptz default now()
);

-- Enable Row Level Security (RLS)
alter table categories enable row level security;
alter table apps enable row level security;
alter table releases enable row level security;
alter table announcements enable row level security;

-- Read policies (authenticated or private-anon as desired)
create policy "Read published apps" on apps for select using (published = true);
create policy "Read categories" on categories for select using (true);
create policy "Read releases" on releases for select using (true);
create policy "Read announcements" on announcements for select using (true);

-- Storage buckets to create manually in Supabase Dashboard (private or public read):
-- 1. fenrir-apks (for APK binaries)
-- 2. fenrir-assets (for icons & screenshots)
