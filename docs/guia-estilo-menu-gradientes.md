# Estilo del menú lateral y gradientes (Portal Salud, skin Onest)

Para replicar el menú del Portal Salud en otro proyecto. Los valores salen tal cual de
`src/main/resources/static/css/onest-skin.css` y `onest-brand.css`. El portal usa el tema comercial Dashbyte
(licencia pagada, no se copia); por eso la sección 4 trae el menú completo en **Bootstrap 5 puro**.

Fuentes: **Montserrat** 600/700 (marca y títulos) e **Inter** 400/500/600 (texto). Íconos: **Remix Icon** (`ri-*-line`).

```html
<link rel="stylesheet" href="https://fonts.googleapis.com/css2?family=Montserrat:wght@600;700&family=Inter:wght@400;500;600&display=swap">
<link rel="stylesheet" href="https://cdn.jsdelivr.net/npm/remixicon@4.2.0/fonts/remixicon.css">
```

---

## 1. Colores

| Token | Valor | Uso en el menú |
|---|---|---|
| `--onest-blue-900` | `#003E75` | Parte alta del degradado del menú |
| (fondo base) | `#050d1a` | Parte baja del degradado (casi negro) |
| `--onest-blue-500` | `#1677BD` | Relleno translúcido del ítem activo |
| `--onest-green-500` | `#39B54A` | Raya izquierda del ítem activo |
| `--onest-green-700` | `#2B9138` | Texto y viñeta del subítem activo |
| (pie del menú) | `#0b1c30` | Fondo del bloque de usuario |
| `--onest-gray-200` | `#E1E6EB` | Línea bajo la franja del logo |

---

## 2. Gradientes

| Elemento | CSS |
|---|---|
| **Fondo del menú** (de abajo hacia arriba: casi negro → azul institucional) | `background: linear-gradient(0deg, #050d1a 0%, #003E75 100%);` |
| **Ítem activo** (azul translúcido que se desvanece a la derecha + raya verde) | `background: linear-gradient(90deg, rgba(22,119,189,.35) 0%, rgba(22,119,189,.12) 100%);`<br>`box-shadow: inset 2px 0 0 #39B54A;` |
| **Subítem activo** (brillo blanco que se desvanece) | `background-image: linear-gradient(90deg, rgba(255,255,255,.14) 0%, rgba(255,255,255,0) 100%);` |
| **Hover de ítem** (sin gradiente) | `background: rgba(255,255,255,.06);` |
| Banda de título de formulario (mismo tono que el menú) | `background: linear-gradient(90deg, #003E75 0%, #0b1c30 100%);` |
| Tarjeta «hero» (ficha del trabajador) | `background: linear-gradient(135deg, #0b3d91, #3b82f6);` |
| Fondo de imágenes del login | `background: linear-gradient(135deg, rgba(0,87,168,.65) 0%, rgba(0,0,0,.3) 100%);` |

---

## 3. Reglas del menú (como están en el portal)

```css
.sidebar { background: linear-gradient(0deg, #050d1a 0%, #003E75 100%); }

/* Título de grupo (EXÁMENES, ANÁLISIS, CLÍNICO...) */
.sidebar .nav-label { color: #fff; letter-spacing: .08em; }

/* Ítem */
.sidebar .nav-link {
  color: #fff;
  border-radius: 6px;
  margin: 1px 10px;
  transition: background-color .15s ease, color .15s ease;
}
.sidebar .nav-link:hover { color: #fff; background: rgba(255,255,255,.06); }
.sidebar .nav-link i { color: inherit; opacity: .95; }

/* Ítem activo o grupo abierto */
.sidebar .nav-link.active,
.sidebar .nav-item.show > .nav-link {
  color: #fff;
  background: linear-gradient(90deg, rgba(22,119,189,.35) 0%, rgba(22,119,189,.12) 100%);
  box-shadow: inset 2px 0 0 #39B54A;
}
.sidebar .nav-link.active i { opacity: 1; }

/* Línea entre grupos: casi invisible sobre el fondo oscuro */
.sidebar-body .nav-group { border-bottom-color: rgba(255,255,255,.08); }

/* Subítems (submenú) */
.sidebar .nav-sub-link { color: #fff; }
.sidebar .nav-sub-link::before { background-color: rgba(255,255,255,.5); }   /* viñeta */
.sidebar .nav-sub-link.active {
  background-image: linear-gradient(90deg, rgba(255,255,255,.14) 0%, rgba(255,255,255,0) 100%);
  color: #2B9138;
  font-weight: 500;
}
.sidebar .nav-sub-link.active i,
.sidebar .nav-sub-link.active::before { color: #2B9138; background-color: #2B9138; }

/* Franja blanca del logo (el logo trae texto azul y verde: sobre oscuro se pierde) */
.sidebar-header { background: #fff; border-bottom: 1px solid #E1E6EB; }

/* Pie con el usuario */
.sidebar-footer, .sidebar-footer-menu { background: #0b1c30; border-color: rgba(255,255,255,.1); box-shadow: none; }
.sidebar-footer-body h6 a, .sidebar-footer-body p, .sidebar-footer-menu a { color: #fff; }
.sidebar-footer-menu a:hover { background-color: rgba(255,255,255,.1); color: #fff; }

/* Chips de rol en el pie */
.sidebar-rol {
  display: inline-block; font-size: 9.5px; font-weight: 600; letter-spacing: .03em; text-transform: uppercase;
  padding: 2px 6px; border-radius: 4px; background: rgba(255,255,255,.12); color: #cbd5e1;
}

/* Header superior: blanco, solo se refuerza la sombra para separarlo del contenido */
.header-main { box-shadow: 0 2px 4px rgba(16,30,54,.08), 0 8px 16px rgba(16,30,54,.06); }
```

---

## 4. Menú completo en Bootstrap 5 puro (sin el tema)

Medidas tomadas de la pantalla del portal: ancho 250 px, franja del logo 72 px, ítem de 38 px de alto con
ícono de 18 px, títulos de grupo de 11 px en mayúsculas.

```html
<aside class="sb">
  <div class="sb-logo"><img src="logo.png" alt="Logo" height="40"></div>
  <nav class="sb-body">
    <div class="sb-label">Análisis</div>
    <a class="sb-link" href="#"><i class="ri-dashboard-line"></i>Dashboard Ejecutivo</a>
    <a class="sb-link" href="#"><i class="ri-map-pin-line"></i>Vista por Predio</a>

    <div class="sb-label">Clínico</div>
    <a class="sb-link active" href="#"><i class="ri-file-list-3-line"></i>Exámenes Médicos</a>
    <a class="sb-link" href="#"><i class="ri-calendar-line"></i>Incapacidades</a>
    <div class="sb-sub">
      <a class="sb-sub-link active" href="#">Subopción activa</a>
      <a class="sb-sub-link" href="#">Otra subopción</a>
    </div>
  </nav>
  <div class="sb-foot">
    <img src="avatar.png" alt="" width="34" height="34" class="rounded-circle">
    <div class="min-w-0">
      <div class="sb-user">NOMBRE DEL USUARIO</div>
      <span class="sb-rol">Médico</span><span class="sb-rol">Analista</span>
    </div>
  </div>
</aside>
```

```css
:root {
  --onest-blue-900: #003E75; --onest-blue-500: #1677BD;
  --onest-green-500: #39B54A; --onest-green-700: #2B9138;
}
body { font-family: "Inter", Arial, sans-serif; }

.sb {
  position: fixed; inset: 0 auto 0 0; width: 250px; display: flex; flex-direction: column;
  background: linear-gradient(0deg, #050d1a 0%, var(--onest-blue-900) 100%);
  color: #fff; z-index: 1030;
}
.sb-logo {
  height: 72px; display: flex; align-items: center; padding: 0 20px;
  background: #fff; border-bottom: 1px solid #E1E6EB;
}
.sb-body { flex: 1; overflow-y: auto; padding: 8px 0 16px; }

.sb-label {
  font-size: 11px; font-weight: 600; text-transform: uppercase; letter-spacing: .08em;
  color: rgba(255,255,255,.65); padding: 16px 20px 6px;
}
.sb-link {
  display: flex; align-items: center; gap: 12px; height: 38px; padding: 0 12px; margin: 1px 10px;
  border-radius: 6px; color: #fff; font-size: 14.5px; font-weight: 500; text-decoration: none;
  transition: background-color .15s ease, color .15s ease;
}
.sb-link i { font-size: 18px; opacity: .95; }
.sb-link:hover { color: #fff; background: rgba(255,255,255,.06); }
.sb-link.active {
  background: linear-gradient(90deg, rgba(22,119,189,.35) 0%, rgba(22,119,189,.12) 100%);
  box-shadow: inset 2px 0 0 var(--onest-green-500);
}
.sb-link.active i { opacity: 1; }

.sb-sub { padding: 2px 0 6px 44px; }
.sb-sub-link {
  position: relative; display: block; padding: 6px 12px 6px 16px; margin-right: 10px; border-radius: 6px;
  color: #fff; font-size: 13.5px; text-decoration: none;
}
.sb-sub-link::before {                                   /* viñeta */
  content: ''; position: absolute; left: 4px; top: 50%; width: 5px; height: 5px; margin-top: -2.5px;
  border-radius: 50%; background-color: rgba(255,255,255,.5);
}
.sb-sub-link.active {
  background-image: linear-gradient(90deg, rgba(255,255,255,.14) 0%, rgba(255,255,255,0) 100%);
  color: var(--onest-green-700); font-weight: 500;
}
.sb-sub-link.active::before { background-color: var(--onest-green-700); }

.sb-foot {
  display: flex; align-items: center; gap: 10px; padding: 12px 16px;
  background: #0b1c30; border-top: 1px solid rgba(255,255,255,.1);
}
.sb-user { font-family: "Montserrat", Arial, sans-serif; font-size: 13px; font-weight: 700;
  white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.sb-rol {
  display: inline-block; margin: 2px 3px 0 0; font-size: 9.5px; font-weight: 600; letter-spacing: .03em;
  text-transform: uppercase; padding: 2px 6px; border-radius: 4px; background: rgba(255,255,255,.12); color: #cbd5e1;
}

/* El contenido se recorre a la derecha del menú */
.contenido { margin-left: 250px; min-height: 100vh; background: #F5F7F9; }
```

---

## 5. Por qué así (para no romperlo al adaptarlo)

- **El azul va en el degradado y en el activo, no como bloque plano:** un azul corporativo plano se ve genérico;
  el degradado casi negro → azul da el tono «ejecutivo».
- **El verde es solo un detalle:** la raya de 2 px del activo y el texto del subítem activo. No se usa como relleno.
- **El logo va sobre franja blanca:** el logo trae texto azul marino y verde; sobre el fondo oscuro se pierde.
- **Las líneas y hovers usan blanco translúcido** (`.06`, `.08`, `.1`), no grises: sobre el degradado un gris fijo
  se ve como raya brillante.
- **El pie no lleva sombra:** el tema original traía una sombra blanca pensada para menú claro; sobre oscuro se
  ve como una nube.
