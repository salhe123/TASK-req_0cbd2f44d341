import { NgModule } from '@angular/core';
import { BrowserModule } from '@angular/platform-browser';
import { HttpClientModule } from '@angular/common/http';
import { FormsModule, ReactiveFormsModule } from '@angular/forms';
import { RouterModule } from '@angular/router';
import { CommonModule } from '@angular/common';

import { AppComponent } from './app.component';
import { CanvasViewerComponent } from './canvas/canvas-viewer.component';
import { LoginComponent } from './views/login/login.component';
import { ProjectsListComponent } from './views/projects-list/projects-list.component';
import { DrawingViewerComponent } from './views/drawing-viewer/drawing-viewer.component';
import { RevisionCompareComponent } from './views/revision-compare/revision-compare.component';
import { UsersAdminComponent } from './views/users-admin/users-admin.component';
import { ProjectAssignmentsComponent } from './views/project-assignments/project-assignments.component';
import { AuditLogComponent } from './views/audit-log/audit-log.component';
import { ProjectImportComponent } from './views/project-import/project-import.component';
import { SearchComponent } from './views/search/search.component';
import { AdminDashboardComponent } from './views/admin-dashboard/admin-dashboard.component';
import { APP_ROUTES } from './app-routes';

@NgModule({
  declarations: [
    AppComponent,
    CanvasViewerComponent,
    LoginComponent,
    ProjectsListComponent,
    DrawingViewerComponent,
    RevisionCompareComponent,
    UsersAdminComponent,
    ProjectAssignmentsComponent,
    AuditLogComponent,
    ProjectImportComponent,
    SearchComponent,
    AdminDashboardComponent
  ],
  imports: [
    BrowserModule,
    CommonModule,
    HttpClientModule,
    FormsModule,
    ReactiveFormsModule,
    RouterModule.forRoot(APP_ROUTES)
  ],
  providers: [],
  bootstrap: [AppComponent]
})
export class AppModule {}
