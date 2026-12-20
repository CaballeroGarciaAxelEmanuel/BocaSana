# 🦷 Boca Sana

App Android nativa para la agenda y el expediente de un consultorio dental pequeño. El paciente agenda sus citas desde el celular y el consultorio (dentista, recepción y asistente) organiza la agenda del día, los expedientes y los tratamientos.

Proyecto final de **Desarrollo de Aplicaciones Móviles Nativas** · ESCOM, IPN · Grupo 7CV1
Profesora: Sandra Luz Morales Guitron
Autor: **Axel Emanuel Caballero García**

---

## Funciones

### Paciente
- Agenda citas **solo en horarios libres**, según el tipo de consulta y su duración (30, 60 o 90 min).
- Horario del consultorio: lunes a viernes 8:00–15:00 y sábados 8:00–13:00; domingos cerrado.
- Pago en efectivo o con tarjeta, con **anticipo del 50 %**.
- Cancela o reagenda hasta **24 h antes**.
- Recordatorios **24 h y 1 h** antes de la cita.
- Califica la atención con estrellas y un comentario.
- Consulta su expediente: datos médicos, historial de citas, indicaciones del consultorio y tratamientos con pagos y avance.
- Contacto rápido: llamar, WhatsApp, cómo llegar y compartir la app.
- Las cuentas de menores las maneja el padre o la madre.

### Consultorio (dentista, recepción y asistente)
- La **agenda del día** aparece primero al abrir.
- Confirma o cancela citas.
- Notas de consulta: una **para el paciente** y otra **privada**.
- Bloquea horarios (comida, cursos, etc.).
- Da de alta pacientes y edita su expediente: nombre, edad, CURP, teléfono, alergias, enfermedades, medicamentos y tipo de sangre.
- Tratamientos con costo total, pagos registrados, saldo pendiente y **avance por sesiones**.
- Ve el promedio de calificaciones y los comentarios.

### Sin citas encimadas
La agenda es una sola en Cloud Firestore. Cada cita se guarda con una **transacción** que revisa los horarios ocupados del día, así que dos personas no pueden tomar el mismo horario, aunque agenden al mismo tiempo desde teléfonos distintos.

---

## Tecnologías

- Kotlin y layouts XML con **View Binding**
- **Material 3**: BottomAppBar con FAB, NavigationView, TabLayout + ViewPager2, RecyclerView
- **Firebase Authentication**: correo y contraseña, con roles
- **Cloud Firestore**: con reglas de seguridad por rol
- AlarmManager + BroadcastReceiver para los recordatorios

### Colecciones de Firestore

| Colección | Contenido |
|---|---|
| `usuarios/{uid}` | Perfil y rol: `paciente`, `dentista`, `recepcion` o `asistente` |
| `citas/{id}` | Citas con estado, pago, calificación y nota para el paciente |
| `ocupados/{dd-MM-yyyy}` | Bloques ocupados del día; evita citas encimadas |
| `notasPrivadas/{citaId}` | Notas que solo ve el consultorio |
| `tratamientos/{id}` | Costo, pagos y avance por sesiones |

---

## Cómo ejecutarla

1. Clona el repositorio y ábrelo en **Android Studio**.
2. Crea un proyecto en [Firebase](https://console.firebase.google.com/) y agrega una app Android con el paquete `com.bocasana.app`.
3. Descarga tu `google-services.json` y colócalo en la carpeta `app/`. No viene en el repositorio.
4. En Firebase activa **Authentication** con correo y contraseña, y **Cloud Firestore**.
5. Copia el contenido de [`firestore.rules`](firestore.rules) en **Firestore → Reglas** y publícalo.
6. Crea la primera cuenta de personal: regístrala en Authentication y en `usuarios/{uid}` agrega el campo `rol: "dentista"` (en minúsculas).
7. Ejecuta la app. Desde el panel de la dentista ya puedes dar de alta pacientes.

---

## Capturas

<!-- Agrega tus capturas en una carpeta docs/ y cambia los nombres -->
| Inicio del paciente | Agendar cita | Panel de la dentista |
|---|---|---|
| ![](docs/inicio.png) | ![](docs/agendar.png) | ![](docs/panel.png) |

---

## Pendiente

- Fotos y radiografías (Cloud Storage, plan Blaze)
- Tema oscuro
- Publicación en Google Play
