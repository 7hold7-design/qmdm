// @ts-check
import { defineConfig } from 'astro/config';
import starlight from '@astrojs/starlight';
import starlightOpenAPI, { openAPISidebarGroups } from 'starlight-openapi';
import mermaid from 'astro-mermaid';

// https://astro.build/config
export default defineConfig({
	site: 'https://qmdm.qrity.kz',
	integrations: [
		// ⚠️ mermaid() ОБЯЗАН идти ПЕРЕД starlight() — иначе Starlight
		// перезапишет markdown.processor и ```mermaid-блоки не отрендерятся.
		// Рендер — client-side (offline, без внешних запросов), тема —
		// автоматически по data-theme (<html>/<body>) Starlight.
		mermaid({
			theme: 'neutral',
			autoTheme: true,
			enableLog: false,
		}),
		starlight({
			title: 'Qurity MDM',
			description:
				'Документация MDM-системы Qurity MDM: архитектура, развёртывание, руководства администратора, внутренние модули и API.',
			logo: {
				light: './src/assets/logo-light.svg',
				dark: './src/assets/logo-dark.svg',
				replacesTitle: false,
			},
			favicon: '/favicon.svg',
			plugins: [
				starlightOpenAPI([
					{
						base: 'api/openapi',
						schema: './openapi.yaml',
						label: 'OpenAPI-справочник',
					},
				]),
			],
			sidebar: [
				{
					label: 'Начало и архитектура',
					items: [
						{ label: 'Введение', slug: 'index' },
						{
							label: 'Архитектура системы',
							items: [
								{ label: 'Обзор системы', slug: 'architecture/overview' },
								{ label: 'Компоненты и топология', slug: 'architecture/components' },
								{ label: 'Контуры API', slug: 'architecture/api-contours' },
								{ label: 'Модель данных', slug: 'architecture/data-model' },
							],
						},
					],
				},
				{
					label: 'Развёртывание',
					items: [
						{ label: 'Быстрый старт', slug: 'deployment/quickstart' },
						{ label: 'Инфраструктура (Docker)', slug: 'deployment/docker' },
						{ label: 'Конфигурация окружения', slug: 'deployment/environment' },
						{ label: 'Боевой контур', slug: 'deployment/production' },
					],
				},
				{
					label: 'Руководство',
					items: [
						{
							label: 'Основные сущности',
							items: [
								{ label: 'Устройства', slug: 'guides/devices' },
								{ label: 'Группы', slug: 'guides/groups' },
								{ label: 'Конфигурации', slug: 'guides/configurations' },
								{ label: 'Приложения', slug: 'guides/applications' },
							],
						},
						{ label: 'Развёртывание устройств', slug: 'guides/enrollment' },
						{
							label: 'Управление устройствами',
							items: [
								{ label: 'Команды', slug: 'guides/commands' },
								{ label: 'Сообщения администратора', slug: 'guides/messages' },
								{ label: 'Геозоны и оповещения', slug: 'guides/geofences-alerts' },
							],
						},
						{
							label: 'Удалённая работа с устройством',
							items: [
								{ label: 'Удалённая поддержка', slug: 'guides/remote-support' },
								{ label: 'Удалённое управление', slug: 'guides/remote-control' },
							],
						},
						{
							label: 'Наблюдаемость и доступ',
							items: [
								{ label: 'Логи и телеметрия', slug: 'guides/logs' },
								{ label: 'Пользователи и роли', slug: 'guides/users-roles' },
							],
						},
					],
				},
				{
					label: 'Внутренние модули',
					items: [
						{
							label: 'Android-агент',
							items: [
								{ label: 'Устройство агента', slug: 'internals/agent-architecture' },
								{ label: 'Фоновые сервисы', slug: 'internals/background-services' },
							],
						},
						{ label: 'Синхронизация конфигурации', slug: 'internals/configuration-sync' },
						{
							label: 'Безопасность',
							items: [
								{ label: 'Криптография и секреты', slug: 'internals/security-crypto' },
								{ label: 'Политики безопасности', slug: 'internals/security-policies' },
							],
						},
					],
				},
				{
					label: 'API-справочник',
					items: [
						{ label: 'Обзор API', slug: 'api/overview' },
						...openAPISidebarGroups,
						{ label: 'Контур устройств (/rest)', slug: 'api/device-api' },
						{ label: 'Контур панели (/api)', slug: 'api/panel-api' },
					],
				},
				{
					label: 'Справочные материалы',
					items: [
						{ label: 'Развёртывание по QR (Android 10)', slug: 'qr-provisioning-android10' },
						{ label: 'API плагинов и «Настройки приложений»', slug: 'plugin-api-and-app-settings' },
						{ label: 'Восстановление доступа в панель (TOTP)', slug: 'panel-access-recovery' },
						{ label: 'SUPL-релей в закрытой сети', slug: 'supl-relay-runbook' },
						{ label: 'Bluetooth — подключение (Just Works)', slug: 'bluetooth-pairing-just-works' },
					],
				},
			],
		}),
	],
});

